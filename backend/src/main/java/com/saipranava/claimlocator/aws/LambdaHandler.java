package com.saipranava.claimlocator.aws;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPEvent;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPResponse;
import com.saipranava.claimlocator.api.ApiHandler;
import com.saipranava.claimlocator.api.ApiRequest;
import com.saipranava.claimlocator.api.ApiResponse;
import com.saipranava.claimlocator.api.AppFactory;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Base64;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;

/**
 * API Gateway (HTTP API, payload v2) entry point. All wiring happens once per instance, at class
 * initialisation, so with SnapStart it is captured in the snapshot and cold starts stay short.
 *
 * @author Sai Pranava Rayaprolu
 */
public final class LambdaHandler
    implements RequestHandler<APIGatewayV2HTTPEvent, APIGatewayV2HTTPResponse> {

  private static final ApiHandler API =
      AppFactory.create(
          new DynamoAddressStore(
              DynamoDbClient.builder()
                  .region(Region.of(System.getenv("AWS_REGION")))
                  .httpClient(UrlConnectionHttpClient.create())
                  .build(),
              System.getenv("ADDRESS_TABLE")),
          System::getenv,
          Clock.systemUTC());

  @Override
  public APIGatewayV2HTTPResponse handleRequest(APIGatewayV2HTTPEvent event, Context context) {
    var http = event.getRequestContext().getHttp();
    String body = event.getBody();
    if (body != null && event.getIsBase64Encoded()) {
      body = new String(Base64.getDecoder().decode(body), StandardCharsets.UTF_8);
    }
    String requestId = event.getRequestContext().getRequestId();
    ApiResponse r =
        API.handle(
            new ApiRequest(
                http.getMethod(),
                http.getPath(),
                body,
                http.getSourceIp(),
                requestId == null ? context.getAwsRequestId() : requestId));
    return APIGatewayV2HTTPResponse.builder()
        .withStatusCode(r.status())
        .withHeaders(r.headers())
        .withBody(r.body())
        .build();
  }
}
