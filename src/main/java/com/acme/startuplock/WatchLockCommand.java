package com.acme.startuplock;

import static java.lang.String.valueOf;
import static java.util.Objects.isNull;
import static java.util.Objects.nonNull;

import io.dropwizard.core.cli.ConfiguredCommand;
import io.dropwizard.core.setup.Bootstrap;
import net.sourceforge.argparse4j.inf.Namespace;
import net.sourceforge.argparse4j.inf.Subparser;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.DynamoDbException;
import software.amazon.awssdk.services.dynamodb.model.GetItemRequest;
import software.amazon.awssdk.services.dynamodb.model.ResourceNotFoundException;

import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/// Prints the lock table's row for the startup lock key every few seconds, until it is stopped. Start it in its own
/// terminal, then start the instances, and watch them take turns holding the lock.
///
/// It only reads the one row for the configured lock key (the same single `GetItem` the lock client uses), so it
/// also works against a real table and does not need permission to scan it. It can be started before DynamoDB Local.
public class WatchLockCommand extends ConfiguredCommand<AppConfiguration> {

    private static final String INTERVAL = "interval";
    private static final int DEFAULT_INTERVAL_SECONDS = 2;
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");

    public WatchLockCommand() {
        super("watch-lock", "Print who holds the startup lock every few seconds, until stopped");
    }

    @Override
    public void configure(Subparser subparser) {
        super.configure(subparser);
        subparser.addArgument("-i", "--" + INTERVAL)
                .dest(INTERVAL)
                .type(Integer.class)
                .setDefault(DEFAULT_INTERVAL_SECONDS)
                .help("seconds between checks (default: " + DEFAULT_INTERVAL_SECONDS + ")");
    }

    @Override
    @SuppressWarnings("java:S106")
    protected void run(Bootstrap<AppConfiguration> bootstrap,
                       Namespace namespace,
                       AppConfiguration configuration) throws Exception {

        int intervalSeconds = namespace.getInt(INTERVAL);
        if (intervalSeconds < 1) {
            throw new IllegalArgumentException("--interval must be at least 1 second");
        }

        var lockConfig = configuration.getStartupLock().withTableNameIfMissing(App.DEFAULT_TABLE_NAME);
        var tableName = lockConfig.tableName();
        var lockKey = lockConfig.resolveLockKey();

        System.out.printf("Watching lock %s in table %s every %d second(s); stop with Ctrl-C%n",
                lockKey, tableName, intervalSeconds);

        try (var dynamoDb = DynamoDbClients.newClient(configuration.getDynamoDb())) {
            //noinspection InfiniteLoopStatement
            while (true) {
                var timestamp = LocalTime.now(ZoneId.systemDefault()).format(TIME_FORMAT);
                var description = describe(dynamoDb, tableName, lockKey);
                System.out.printf("%s  %s%n", timestamp, description);
                Thread.sleep(Duration.ofSeconds(intervalSeconds));
            }
        }
    }

    /// One line saying who holds the lock. The version changes every time the holder's heartbeat renews the lease,
    /// so watching it change shows that the holder is alive.
    private static String describe(DynamoDbClient dynamoDb, String tableName, String lockKey) {
        try {
            var response = dynamoDb.getItem(GetItemRequest.builder()
                    .tableName(tableName)
                    .key(Map.of("key", AttributeValue.fromS(lockKey)))
                    .consistentRead(true)
                    .build());

            if (!response.hasItem()) {
                return "not held";
            }

            var item = response.item();
            return "held by %s (lease %s ms, version %s)".formatted(
                    text(item.get("ownerName")),
                    text(item.get("leaseDuration")),
                    abbreviate(text(item.get("recordVersionNumber"))));
        } catch (ResourceNotFoundException _) {
            return "table %s does not exist; create it first (see the README)".formatted(tableName);
        } catch (DynamoDbException e) {
            // For example access denied, which is useful to see when trying this against a real table
            return "DynamoDB returned an error: " + e.getMessage();
        } catch (SdkClientException e) {
            return "cannot reach DynamoDB: " + e.getMessage();
        }
    }

    private static String text(AttributeValue value) {
        if (isNull(value)) {
            return "?";
        }
        return nonNull(value.s()) ? value.s() : valueOf(value.n());
    }

    private static String abbreviate(String version) {
        return version.length() > 8 ? version.substring(0, 8) : version;
    }
}
