package com.acme.startuplock;

import java.time.Duration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.client.config.ClientOverrideConfiguration;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;

final class DynamoDbClients {

    private DynamoDbClients() {
    }

    /**
     * Builds a client with the same timeouts as the bundle's own default client (2 seconds per attempt, 5 seconds per
     * call), but pointing at DynamoDB Local when the settings have an endpoint.
     */
    static DynamoDbClient newClient(DynamoDbSettings settings) {
        var builder = DynamoDbClient.builder()
                .region(Region.of(settings.region()))
                .overrideConfiguration(ClientOverrideConfiguration.builder()
                        .apiCallAttemptTimeout(Duration.ofSeconds(2))
                        .apiCallTimeout(Duration.ofSeconds(5))
                        .build());

        if (settings.local()) {
            builder.endpointOverride(settings.endpoint())
                    .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("local", "local")));
        }

        return builder.build();
    }
}
