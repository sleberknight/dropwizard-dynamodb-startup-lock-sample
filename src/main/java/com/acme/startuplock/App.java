package com.acme.startuplock;

import com.codahale.metrics.health.HealthCheck;
import io.dropwizard.core.Application;
import io.dropwizard.core.setup.Bootstrap;
import io.dropwizard.core.setup.Environment;
import io.dropwizard.lifecycle.Managed;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.jetty.server.ServerConnector;
import org.kiwiproject.dynamodb.startuplock.StartupLockBundle;

import java.util.Arrays;

/**
 * Run several of these at once to watch {@link StartupLockBundle} make them start one at a time.
 */
@Slf4j
public class App extends Application<AppConfiguration> {

    /** The name of this application, which is also the prefix of the owner name in the lock table. */
    static final String APP_NAME = "startup-lock-sample";

    /**
     * The lock table when the YAML does not name one, as a base application would supply it for every service.
     * It is shared by many applications, so unlike {@link #APP_NAME} it is not specific to this one.
     */
    static final String DEFAULT_TABLE_NAME = "startup-locks";

    public static void main(String[] args) throws Exception {
        new App().run(args);
    }

    @Override
    public String getName() {
        return APP_NAME;
    }

    @Override
    public void initialize(Bootstrap<AppConfiguration> bootstrap) {
        // Added before anything that does startup work, so the lock is taken before that work starts
        bootstrap.addBundle(new StartupLockBundle<>(
                config -> config.getStartupLock().withTableNameIfMissing(DEFAULT_TABLE_NAME),
                config -> ownerName(),
                config -> DynamoDbClients.newClient(config.getDynamoDb())));

        bootstrap.addCommand(new DynamoDbLocalCommand());
    }

    @Override
    public void run(AppConfiguration configuration, Environment environment) {
        var startupDelay = configuration.getStartupDelay().toJavaDuration();

        // Managed objects start while the server starts, which is before the bundle releases the lock, so this
        // is "startup work" that other instances have to wait for
        environment.lifecycle().manage(new Managed() {
            @Override
            public void start() throws Exception {
                LOG.info("{} is starting up (holding the startup lock, if it got it) for {}", ownerName(), startupDelay);
                Thread.sleep(startupDelay.toMillis());
                LOG.info("{} finished its startup work", ownerName());
            }
        });

        // Only so that Dropwizard does not log its "no healthchecks" banner, which would clutter the logs
        environment.healthChecks().register("sample", new HealthCheck() {
            @Override
            protected Result check() {
                return Result.healthy();
            }
        });

        environment.lifecycle().addServerLifecycleListener(server ->
                LOG.info("{} started; ports: {}", ownerName(), Arrays.stream(server.getConnectors())
                        .filter(ServerConnector.class::isInstance)
                        .map(connector -> connector.getName() + "=" + ((ServerConnector) connector).getLocalPort())
                        .toList()));
    }

    /**
     * The owner name has no port, since ports are assigned dynamically after the lock is taken. The process id
     * tells instances apart.
     */
    static String ownerName() {
        return APP_NAME + "-pid" + ProcessHandle.current().pid();
    }
}
