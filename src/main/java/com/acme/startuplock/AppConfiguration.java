package com.acme.startuplock;

import io.dropwizard.core.Configuration;
import io.dropwizard.util.Duration;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;
import org.kiwiproject.dynamodb.startuplock.StartupLockConfiguration;

@Getter
@Setter
public class AppConfiguration extends Configuration {

    /// All of it can be left out of the YAML: the lock is enabled, and the table name and lock key use the defaults.
    @NotNull
    private StartupLockConfiguration startupLock = new StartupLockConfiguration(null, null, null, null);

    @NotNull
    private DynamoDbSettings dynamoDb = new DynamoDbSettings(null, null);

    /// How long this instance pretends to take to start, while it holds the startup lock. Make it long enough to
    /// see other instances wait.
    @NotNull
    private Duration startupDelay = Duration.seconds(10);
}
