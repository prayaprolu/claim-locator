package com.saipranava.claimlocator.aws;

import com.saipranava.claimlocator.core.geocode.AddressImportFormat;
import com.saipranava.claimlocator.core.geocode.AddressRecord;
import com.saipranava.claimlocator.core.geocode.AddressStore;
import com.saipranava.claimlocator.core.geocode.AddressStoreUnavailableException;
import java.util.List;
import java.util.Map;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.QueryRequest;

/**
 * LINZ addresses in DynamoDB: one eventually-consistent Query per lookup (partition = road key,
 * {@code begins_with} on the street number). Typical cost: 0.5 RCU per lookup, more for large
 * apartment buildings because every unit is an item.
 *
 * @author Sai Pranava Rayaprolu
 */
public final class DynamoAddressStore implements AddressStore {

  private final DynamoDbClient client;
  private final String tableName;

  public DynamoAddressStore(DynamoDbClient client, String tableName) {
    this.client = client;
    this.tableName = tableName;
  }

  @Override
  public List<AddressRecord> find(String roadKey, String number) {
    QueryRequest query =
        QueryRequest.builder()
            .tableName(tableName)
            .keyConditionExpression("pk = :pk AND begins_with(sk, :num)")
            .expressionAttributeValues(
                Map.of(
                    ":pk", AttributeValue.fromS(roadKey),
                    ":num", AttributeValue.fromS(AddressImportFormat.sortKeyPrefix(number))))
            .limit(MAX_RESULTS)
            .build();
    try {
      return client.query(query).items().stream().map(DynamoAddressStore::toRecord).toList();
    } catch (SdkException e) {
      throw new AddressStoreUnavailableException("DynamoDB query failed", e);
    }
  }

  private static AddressRecord toRecord(Map<String, AttributeValue> item) {
    return AddressImportFormat.fromRow(
        name -> {
          AttributeValue v = item.get(name);
          return v == null ? null : v.s();
        });
  }
}
