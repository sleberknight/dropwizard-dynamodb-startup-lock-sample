package com.acme.startuplock;

import io.dropwizard.core.cli.ConfiguredCommand;
import io.dropwizard.core.setup.Bootstrap;
import java.util.concurrent.CountDownLatch;
import lombok.extern.slf4j.Slf4j;
import net.sourceforge.argparse4j.inf.Namespace;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeDefinition;
import software.amazon.awssdk.services.dynamodb.model.BillingMode;
import software.amazon.awssdk.services.dynamodb.model.CreateTableRequest;
import software.amazon.awssdk.services.dynamodb.model.KeySchemaElement;
import software.amazon.awssdk.services.dynamodb.model.KeyType;
import software.amazon.awssdk.services.dynamodb.model.ScalarAttributeType;
import software.amazon.dynamodb.services.local.main.ServerRunner;

/**
 * Runs an in-memory DynamoDB Local (no Docker needed) on the port of {@code dynamoDb.endpoint}, creates the lock
 * table in it, and keeps running until it is stopped. Start it once, then start the instances.
 */
@Slf4j
public class DynamoDbLocalCommand extends ConfiguredCommand<AppConfiguration> {

    public DynamoDbLocalCommand() {
        super("dynamodb-local", "Run an in-memory DynamoDB Local with the startup lock table, until stopped");
    }

    @Override
    protected void run(Bootstrap<AppConfiguration> bootstrap,
                       Namespace namespace,
                       AppConfiguration configuration) throws Exception {

        var settings = configuration.getDynamoDb();
        if (!settings.local()) {
            throw new IllegalStateException("dynamoDb.endpoint must be set, for example http://localhost:8000");
        }

        var tableName = configuration.getStartupLock().withTableNameIfMissing(App.DEFAULT_TABLE_NAME).tableName();
        var port = settings.endpoint().getPort();

        var server = ServerRunner.createServerFromCommandLineArgs(
                new String[]{"-inMemory", "-disableTelemetry", "-port", String.valueOf(port)});
        server.start();
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                server.stop();
            } catch (Exception ignored) {
                // shutting down anyway
            }
        }));

        try (var dynamoDb = DynamoDbClients.newClient(settings)) {
            createLockTable(dynamoDb, tableName);
        }

        LOG.info("DynamoDB Local is running at {} with lock table {}; stop it with Ctrl-C",
                settings.endpoint(), tableName);
        new CountDownLatch(1).await();
    }

    private static void createLockTable(DynamoDbClient dynamoDb, String tableName) {
        dynamoDb.createTable(CreateTableRequest.builder()
                .tableName(tableName)
                .keySchema(KeySchemaElement.builder().attributeName("key").keyType(KeyType.HASH).build())
                .attributeDefinitions(AttributeDefinition.builder()
                        .attributeName("key").attributeType(ScalarAttributeType.S).build())
                .billingMode(BillingMode.PAY_PER_REQUEST)
                .build());
    }
}
