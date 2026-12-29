// Author: Sai Pranava Rayaprolu
import * as cdk from "aws-cdk-lib";
import { Construct } from "constructs";
import * as apigw from "aws-cdk-lib/aws-apigatewayv2";
import { HttpLambdaIntegration } from "aws-cdk-lib/aws-apigatewayv2-integrations";
import * as budgets from "aws-cdk-lib/aws-budgets";
import * as cloudwatch from "aws-cdk-lib/aws-cloudwatch";
import * as cwActions from "aws-cdk-lib/aws-cloudwatch-actions";
import * as dynamodb from "aws-cdk-lib/aws-dynamodb";
import * as iam from "aws-cdk-lib/aws-iam";
import * as lambda from "aws-cdk-lib/aws-lambda";
import * as logs from "aws-cdk-lib/aws-logs";
import * as s3assets from "aws-cdk-lib/aws-s3-assets";
import * as sns from "aws-cdk-lib/aws-sns";
import * as subs from "aws-cdk-lib/aws-sns-subscriptions";

export interface ClaimLocatorProps extends cdk.StackProps {
  alertEmail: string;
  addressFile: string;
  lambdaJar: string;
  siteDir: string;
  siteHandlerDir: string;
  tieBreakPolicy: string;
  monthlyBudgetUsd: number;
}

/**
 * Everything in one stack so `cdk destroy` removes it all:
 * API Gateway HTTP API -> Lambda (Node, the site) and Lambda (Java 21, the API) -> DynamoDB (LINZ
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

    // ---------- Front end: the built React app, served by a small Lambda ----------
    // Its own function and role, so the public file server cannot read the address table.
    const siteLogGroup = new logs.LogGroup(this, "SiteLogs", {
      retention: logs.RetentionDays.TWO_WEEKS,
      removalPolicy: cdk.RemovalPolicy.DESTROY,
    });
    const siteRole = new iam.Role(this, "SiteFunctionRole", {
      assumedBy: new iam.ServicePrincipal("lambda.amazonaws.com"),
      description: "Runtime role: write own logs. Nothing else.",
    });
    siteRole.addToPolicy(
      new iam.PolicyStatement({
        actions: ["logs:CreateLogStream", "logs:PutLogEvents"],
        resources: [siteLogGroup.logGroupArn],
      }),
    );
    const siteFn = new lambda.Function(this, "SiteFunction", {
      runtime: lambda.Runtime.NODEJS_22_X,
      architecture: lambda.Architecture.ARM_64,
      handler: "index.handler",
      code: lambda.Code.fromAsset(props.siteHandlerDir, { exclude: ["*.test.mjs"] }),
      // The built site is a layer, which Lambda unpacks into /opt.
      layers: [
        new lambda.LayerVersion(this, "SiteFiles", {
          code: lambda.Code.fromAsset(props.siteDir),
          description: "Built React app",
        }),
      ],
      environment: { SITE_ROOT: "/opt" },
      memorySize: 512,
      timeout: cdk.Duration.seconds(5),
      role: siteRole,
      logGroup: siteLogGroup,
    });

    // ---------- HTTP API: one address for site and API, so no CORS is needed or allowed ----------
    const api = new apigw.HttpApi(this, "Api", {
      description: "Claim location site and API",
      createDefaultStage: false,
    });
    // 300 rps / 600 burst: above a storm (20 lookups/s, each with up to 5 page files) plus abuse
    // (100 rps), so one abuser cannot throttle genuine users at the gateway; per-IP limits in the
    // API Lambda reject the abuser cheaply.
    new apigw.HttpStage(this, "ApiStage", {
      httpApi: api,
      stageName: "$default",
      autoDeploy: true,
      throttle: { rateLimit: 300, burstLimit: 600 },
    });
    const integration = new HttpLambdaIntegration("ApiIntegration", live);
    api.addRoutes({ path: "/v1/locate", methods: [apigw.HttpMethod.POST], integration });
    api.addRoutes({ path: "/v1/health", methods: [apigw.HttpMethod.GET], integration });

    const siteIntegration = new HttpLambdaIntegration("SiteIntegration", siteFn);
    for (const path of ["/", "/{proxy+}"]) {
      api.addRoutes({ path, methods: [apigw.HttpMethod.GET], integration: siteIntegration });
    }

    // ---------- Alerting ----------
    const alerts = new sns.Topic(this, "Alerts", { enforceSSL: true });
    alerts.addSubscription(new subs.EmailSubscription(props.alertEmail));
    // enforceSSL gives the topic its own policy, which replaces the SNS default that lets this
    // account publish. So each sender must be allowed here, or its alerts are silently dropped.
    const allowPublish = (service: string, sourceArn: string) =>
      alerts.addToResourcePolicy(
        new iam.PolicyStatement({
          principals: [new iam.ServicePrincipal(service)],
          actions: ["sns:Publish"],
          resources: [alerts.topicArn],
          conditions: {
            StringEquals: { "aws:SourceAccount": this.account },
            ArnLike: { "aws:SourceArn": sourceArn },
          },
        }),
      );
    allowPublish(
      "cloudwatch.amazonaws.com",
      `arn:aws:cloudwatch:${this.region}:${this.account}:alarm:*`,
    );
    allowPublish("budgets.amazonaws.com", `arn:aws:budgets::${this.account}:*`);

    const dims = { ApiId: api.apiId, Stage: "$default" };
    // Wake-up alarm: customers cannot report incidents (address store down, bug, bad deploy).
    const serverErrors = new cloudwatch.Alarm(this, "Api5xxAlarm", {
      alarmDescription:
        "Customers are getting server errors. Check the ApiLogs log group (event=address_store_unavailable or unhandled_error), then SiteLogs.",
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

    // Alerts go through the topic, so one confirmed email covers alarms and budget. CloudFormation
    // replaces a budget when its notifications change, so change budgetName as well if you edit them.
    const budget = new budgets.CfnBudget(this, "MonthlyBudget", {
      budget: {
        budgetName: `claim-locator-monthly-${props.monthlyBudgetUsd}usd`,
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
        subscribers: [{ subscriptionType: "SNS", address: alerts.topicArn }],
      })),
    });
    budget.node.addDependency(alerts);

    new cdk.CfnOutput(this, "SiteUrl", { value: api.apiEndpoint });
    new cdk.CfnOutput(this, "ApiUrl", { value: api.apiEndpoint });
    new cdk.CfnOutput(this, "AddressTable", { value: addresses.tableName });
  }
}
