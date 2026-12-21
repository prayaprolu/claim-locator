// Author: Sai Pranava Rayaprolu
import * as cdk from "aws-cdk-lib";
import { Construct } from "constructs";
import * as apigw from "aws-cdk-lib/aws-apigatewayv2";
import { HttpLambdaIntegration } from "aws-cdk-lib/aws-apigatewayv2-integrations";
import * as budgets from "aws-cdk-lib/aws-budgets";
import * as cloudfront from "aws-cdk-lib/aws-cloudfront";
import * as origins from "aws-cdk-lib/aws-cloudfront-origins";
import * as cloudwatch from "aws-cdk-lib/aws-cloudwatch";
import * as cwActions from "aws-cdk-lib/aws-cloudwatch-actions";
import * as dynamodb from "aws-cdk-lib/aws-dynamodb";
import * as iam from "aws-cdk-lib/aws-iam";
import * as lambda from "aws-cdk-lib/aws-lambda";
import * as logs from "aws-cdk-lib/aws-logs";
import * as s3 from "aws-cdk-lib/aws-s3";
import * as s3assets from "aws-cdk-lib/aws-s3-assets";
import * as s3deploy from "aws-cdk-lib/aws-s3-deployment";
import * as sns from "aws-cdk-lib/aws-sns";
import * as subs from "aws-cdk-lib/aws-sns-subscriptions";

export interface ClaimLocatorProps extends cdk.StackProps {
  alertEmail: string;
  addressFile: string;
  lambdaJar: string;
  siteDir: string;
  tieBreakPolicy: string;
  monthlyBudgetUsd: number;
}

/**
 * Everything in one stack so `cdk destroy` removes it all:
 * CloudFront + private S3 (site) -> API Gateway HTTP API -> Lambda (Java 21) -> DynamoDB (LINZ
 * addresses), plus logs, alarms, an SNS email topic and a monthly AWS Budget.
 */
export class ClaimLocatorStack extends cdk.Stack {
  constructor(scope: Construct, id: string, props: ClaimLocatorProps) {
    super(scope, id, props);

    // ---------- Address data (LINZ NZ Addresses, imported from S3 at table creation) ----------
    // A new address file => new asset hash => CloudFormation replaces the table with a fresh
    // import. Reads: 20 RCU provisioned, inside the always-free 25 RCU/25 WCU.
    const addressAsset = new s3assets.Asset(this, "AddressImportFile", { path: props.addressFile });
    const addresses = new dynamodb.Table(this, "Addresses", {
      partitionKey: { name: "pk", type: dynamodb.AttributeType.STRING },
      sortKey: { name: "sk", type: dynamodb.AttributeType.STRING },
      billingMode: dynamodb.BillingMode.PROVISIONED,
      readCapacity: 20,
      writeCapacity: 1,
      importSource: {
        bucket: addressAsset.bucket,
        keyPrefix: addressAsset.s3ObjectKey,
        compressionType: dynamodb.InputCompressionType.GZIP,
        inputFormat: dynamodb.InputFormat.csv(),
      },
      removalPolicy: cdk.RemovalPolicy.DESTROY,
    });

    // ---------- Lambda (least-privilege role written by hand, no managed policies) ----------
    const logGroup = new logs.LogGroup(this, "ApiLogs", {
      retention: logs.RetentionDays.TWO_WEEKS,
      removalPolicy: cdk.RemovalPolicy.DESTROY,
    });
    const role = new iam.Role(this, "ApiFunctionRole", {
      assumedBy: new iam.ServicePrincipal("lambda.amazonaws.com"),
      description: "Runtime role: write own logs, query the address table. Nothing else.",
    });
    role.addToPolicy(
      new iam.PolicyStatement({
        actions: ["logs:CreateLogStream", "logs:PutLogEvents"],
        resources: [logGroup.logGroupArn],
      }),
    );
    role.addToPolicy(
      new iam.PolicyStatement({
        actions: ["dynamodb:Query"],
        resources: [addresses.tableArn],
      }),
    );

    const fn = new lambda.Function(this, "ApiFunction", {
      runtime: lambda.Runtime.JAVA_21,
      architecture: lambda.Architecture.ARM_64,
      handler: "com.saipranava.claimlocator.aws.LambdaHandler::handleRequest",
      code: lambda.Code.fromAsset(props.lambdaJar),
      memorySize: 1024,
      timeout: cdk.Duration.seconds(10),
      role,
      logGroup,
      snapStart: lambda.SnapStartConf.ON_PUBLISHED_VERSIONS,
      environment: {
        ADDRESS_TABLE: addresses.tableName,
        TIE_BREAK_POLICY: props.tieBreakPolicy,
        RATE_LIMIT_PER_MINUTE: "30",
        JAVA_TOOL_OPTIONS: "-XX:+TieredCompilation -XX:TieredStopAtLevel=1",
      },
    });
    cdk.Annotations.of(fn).acknowledgeWarning(
      "@aws-cdk/aws-lambda:snapStartRequirePublish",
      "A version is published via fn.currentVersion and served through the 'live' alias.",
    );
    const live = new lambda.Alias(this, "ApiFunctionLive", {
      aliasName: "live",
      version: fn.currentVersion,
    });

    // ---------- Front end: private bucket, CloudFront with OAC, strict security headers ----------
    const siteBucket = new s3.Bucket(this, "SiteBucket", {
      blockPublicAccess: s3.BlockPublicAccess.BLOCK_ALL,
      encryption: s3.BucketEncryption.S3_MANAGED,
      enforceSSL: true,
      removalPolicy: cdk.RemovalPolicy.DESTROY,
      autoDeleteObjects: true,
    });

    const apiOrigin = `https://*.execute-api.${this.region}.amazonaws.com`;
    const headers = new cloudfront.ResponseHeadersPolicy(this, "SecurityHeaders", {
      securityHeadersBehavior: {
        contentSecurityPolicy: {
          contentSecurityPolicy: [
            "default-src 'self'",
            `connect-src 'self' ${apiOrigin}`,
            "img-src 'self' data:",
            "style-src 'self'",
            "script-src 'self'",
            "object-src 'none'",
            "base-uri 'self'",
            "form-action 'self'",
            "frame-ancestors 'none'",
          ].join("; "),
          override: true,
        },
        strictTransportSecurity: {
          accessControlMaxAge: cdk.Duration.days(365),
          includeSubdomains: true,
          override: true,
        },
        contentTypeOptions: { override: true },
        frameOptions: { frameOption: cloudfront.HeadersFrameOption.DENY, override: true },
        referrerPolicy: {
          referrerPolicy: cloudfront.HeadersReferrerPolicy.NO_REFERRER,
          override: true,
        },
      },
    });

    const site = new cloudfront.Distribution(this, "Site", {
      defaultRootObject: "index.html",
      defaultBehavior: {
        origin: origins.S3BucketOrigin.withOriginAccessControl(siteBucket),
        viewerProtocolPolicy: cloudfront.ViewerProtocolPolicy.REDIRECT_TO_HTTPS,
        responseHeadersPolicy: headers,
      },
    });
    const siteOrigin = `https://${site.distributionDomainName}`;

    // ---------- API: HTTP API, CORS locked to the site, stage-wide throttle as backstop ----------
    const api = new apigw.HttpApi(this, "Api", {
      description: "Claim location API",
      createDefaultStage: false,
      corsPreflight: {
        allowOrigins: [siteOrigin],
        allowMethods: [apigw.CorsHttpMethod.GET, apigw.CorsHttpMethod.POST],
        allowHeaders: ["content-type"],
        exposeHeaders: ["x-request-id"],
        maxAge: cdk.Duration.days(1),
      },
    });
    // 150 rps / 300 burst: above storm (20 rps) + abuse (100 rps) so a single abuser cannot
    // throttle genuine users at the gateway; per-IP limits in Lambda reject the abuser cheaply.
    new apigw.HttpStage(this, "ApiStage", {
      httpApi: api,
      stageName: "$default",
      autoDeploy: true,
      throttle: { rateLimit: 150, burstLimit: 300 },
    });
    const integration = new HttpLambdaIntegration("ApiIntegration", live);
    api.addRoutes({ path: "/v1/locate", methods: [apigw.HttpMethod.POST], integration });
    api.addRoutes({ path: "/v1/health", methods: [apigw.HttpMethod.GET], integration });

    new s3deploy.BucketDeployment(this, "DeploySite", {
      destinationBucket: siteBucket,
      sources: [
        s3deploy.Source.asset(props.siteDir),
        s3deploy.Source.jsonData("config.json", { apiBaseUrl: api.apiEndpoint }),
      ],
      distribution: site,
      distributionPaths: ["/*"],
    });

    // ---------- Alerting ----------
    const alerts = new sns.Topic(this, "Alerts", { enforceSSL: true });
    alerts.addSubscription(new subs.EmailSubscription(props.alertEmail));

    const dims = { ApiId: api.apiId, Stage: "$default" };
    // Wake-up alarm: customers cannot report incidents (address store down, bug, bad deploy).
    const serverErrors = new cloudwatch.Alarm(this, "Api5xxAlarm", {
      alarmDescription:
        "Customers are getting server errors from /v1/locate. Check the ApiLogs log group (event=address_store_unavailable or unhandled_error).",
      metric: new cloudwatch.Metric({
        namespace: "AWS/ApiGateway",
        metricName: "5xx",
        dimensionsMap: dims,
        statistic: "Sum",
        period: cdk.Duration.minutes(5),
      }),
      threshold: 5,
      evaluationPeriods: 1,
      comparisonOperator: cloudwatch.ComparisonOperator.GREATER_THAN_OR_EQUAL_TO_THRESHOLD,
      treatMissingData: cloudwatch.TreatMissingData.NOT_BREACHING,
    });
    serverErrors.addAlarmAction(new cwActions.SnsAction(alerts));

    // Cost/abuse alarm: ~10x normal hourly volume. Not a wake-up, but act within the day.
    const volume = new cloudwatch.Alarm(this, "ApiVolumeAlarm", {
      alarmDescription: "Request volume far above normal: possible abuse; check cost and 4xx rate.",
      metric: new cloudwatch.Metric({
        namespace: "AWS/ApiGateway",
        metricName: "Count",
        dimensionsMap: dims,
        statistic: "Sum",
        period: cdk.Duration.hours(1),
      }),
      threshold: 50_000,
      evaluationPeriods: 1,
      comparisonOperator: cloudwatch.ComparisonOperator.GREATER_THAN_OR_EQUAL_TO_THRESHOLD,
      treatMissingData: cloudwatch.TreatMissingData.NOT_BREACHING,
    });
    volume.addAlarmAction(new cwActions.SnsAction(alerts));

    new budgets.CfnBudget(this, "MonthlyBudget", {
      budget: {
        budgetName: `claim-locator-${props.monthlyBudgetUsd}usd`,
        budgetType: "COST",
        timeUnit: "MONTHLY",
        budgetLimit: { amount: props.monthlyBudgetUsd, unit: "USD" },
      },
      notificationsWithSubscribers: [
        { threshold: 20, notificationType: "ACTUAL" },
        { threshold: 80, notificationType: "ACTUAL" },
        { threshold: 100, notificationType: "FORECASTED" },
      ].map((n) => ({
        notification: { ...n, comparisonOperator: "GREATER_THAN", thresholdType: "PERCENTAGE" },
        subscribers: [{ subscriptionType: "EMAIL", address: props.alertEmail }],
      })),
    });

    new cdk.CfnOutput(this, "SiteUrl", { value: siteOrigin });
    new cdk.CfnOutput(this, "ApiUrl", { value: api.apiEndpoint });
    new cdk.CfnOutput(this, "AddressTable", { value: addresses.tableName });
  }
}
