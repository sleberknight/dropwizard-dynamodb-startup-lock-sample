package com.acme.startuplock;

import static java.util.Objects.isNull;
import static java.util.Objects.nonNull;

import java.net.URI;

/**
 * Which DynamoDB the sample talks to. With an {@code endpoint} (for example {@code http://localhost:8000}) it talks
 * to DynamoDB Local, using made-up credentials. Without one it talks to real AWS, using the default region and
 * credentials chains, except that the region can be set here.
 *
 * @param endpoint the DynamoDB Local endpoint, or null for real AWS
 * @param region   the AWS region, {@code us-east-1} when not set
 */
public record DynamoDbSettings(URI endpoint, String region) {

    public DynamoDbSettings {
        if (isNull(region) || region.isBlank()) {
            region = "us-east-1";
        }
    }

    boolean local() {
        return nonNull(endpoint);
    }
}
