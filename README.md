### Dropwizard DynamoDB Startup Lock Sample

[![Build](https://github.com/sleberknight/dropwizard-dynamodb-startup-lock-sample/actions/workflows/build.yml/badge.svg?branch=main)](https://github.com/sleberknight/dropwizard-dynamodb-startup-lock-sample/actions/workflows/build.yml?query=branch%3Amain)

A small Dropwizard application for trying out
[dropwizard-dynamodb-startup-lock](https://github.com/kiwiproject/dropwizard-dynamodb-startup-lock) by running
several instances at once, against DynamoDB Local (no Docker needed) or a real DynamoDB table.

Each instance uses dynamic ports, like almost all real services, and pretends to take a while to start (`startupDelay`,
10 seconds by default) while it holds the startup lock. Start several together and the logs show them taking the lock
one at a time.

## Quick start

This sample is built and run with Java 25, the version services use; the libraries themselves only need Java 17. With
[SDKMAN](https://sdkman.io), `sdk env` in this directory switches to the JDK in `.sdkmanrc` (or it happens automatically
with `sdkman_auto_env=true`).

Run everything from this project's directory. `dynamodb-local` and `watch-lock` are commands built into this
application's jar: the first runs an in-memory DynamoDB Local, so there is nothing else to install and Docker is not
needed, and the second prints who holds the lock.

1. Build it, once, in this project's directory (the one with this README and the sample's `pom.xml`). The library
   is downloaded from Maven Central. The jar is
   `target/dropwizard-dynamodb-startup-lock-sample-0.1.0-SNAPSHOT.jar`, with `-sample` in its name; the library's own jar
   has no `-sample` and cannot be run:

   ```shell
   mvn package
   ```

2. In one terminal, start DynamoDB Local. It creates the lock table and runs until you stop it with Ctrl-C. It is
   ready when it logs `DynamoDB Local is running at http://localhost:8000`:

   ```shell
   java -jar target/dropwizard-dynamodb-startup-lock-sample-0.1.0-SNAPSHOT.jar dynamodb-local config-local.yml
   ```

3. In another terminal, watch the lock. It prints who holds it every 2 seconds (`-i 1` for every second):

   ```shell
   java -jar target/dropwizard-dynamodb-startup-lock-sample-0.1.0-SNAPSHOT.jar watch-lock config-local.yml
   ```

4. In two or more other terminals, start instances at the same time, and watch them take the lock one at a time:

   ```shell
   java -Ddw.startupDelay=6s -jar target/dropwizard-dynamodb-startup-lock-sample-0.1.0-SNAPSHOT.jar server config-local.yml
   ```

DynamoDB Local uses port 8000, from `dynamoDb.endpoint` in `config-local.yml`. If something else is using that port,
change the endpoint there. The sections below have more detail, a single command that starts three instances, and
other things to try.

## Build

The sample depends on version 0.1.0 of the library, which is downloaded from Maven Central, so there is nothing to
install first. Build the sample in this project's directory:

```shell
cd path/to/dropwizard-dynamodb-startup-lock-sample
mvn package
```

To try unreleased changes to the library instead, run `mvn install` in the **library's** directory, then set
`dynamodb-startup-lock.version` in this project's `pom.xml` to the snapshot version you installed.

This is not a shaded jar, because DynamoDB Local's native SQLite libraries are not jars and cannot be shaded. The
dependencies are copied to `target/lib` and the jar's manifest refers to them, so `java -jar` works as usual as long as
`target/lib` stays next to the jar.

## Try it with DynamoDB Local

In one terminal, start DynamoDB Local. It runs in-memory on the port of `dynamoDb.endpoint` in `config-local.yml`,
creates the lock table, and runs until you stop it with Ctrl-C:

```shell
java -jar target/dropwizard-dynamodb-startup-lock-sample-0.1.0-SNAPSHOT.jar dynamodb-local config-local.yml
```

In another terminal, start three instances at the same time, each logging to its own file (`-Ddw.` overrides a setting
in the YAML, here to shorten the startup delay):

```shell
mkdir -p logs
for i in 1 2 3; do
  java -Ddw.startupDelay=6s -jar target/dropwizard-dynamodb-startup-lock-sample-0.1.0-SNAPSHOT.jar \
      server config-local.yml > logs/instance-$i.log 2>&1 &
done
```

To watch the lock while they start, run `watch-lock` in another terminal first (see "Watching the lock" below).

When they have all started, show what happened in order:

```shell
grep -h "Acquired startup lock\|Released startup lock\|started; ports" logs/instance-*.log | sort
```

A run looked like this (owner names are the process ids). Each instance acquired the lock about 7 seconds after the one
before it: 6 seconds of startup work, plus up to one second until the waiting instances poll again.

```
12:18:45.903 Acquired startup lock kiwi-startup-lock-sample-localhost as startup-lock-sample-pid33239
12:18:52.136 Released startup lock kiwi-startup-lock-sample-localhost
12:18:53.027 Acquired startup lock kiwi-startup-lock-sample-localhost as startup-lock-sample-pid33244
12:18:59.234 Released startup lock kiwi-startup-lock-sample-localhost
12:19:00.138 Acquired startup lock kiwi-startup-lock-sample-localhost as startup-lock-sample-pid33242
12:19:06.361 Released startup lock kiwi-startup-lock-sample-localhost
```

The instances keep running. Stop them with `kill %1 %2 %3` in the shell that started them (or `jobs`, then `fg` and
Ctrl-C), then stop DynamoDB Local with Ctrl-C.

## Watching the lock

`watch-lock` reads the lock's row from the table every few seconds and prints one line, so you can see which instance
holds the lock while the others wait. It uses the same YAML file as the instances, so it looks at the same table and
lock key. It can be started before DynamoDB Local (it says it cannot reach DynamoDB until it is up), and it runs until
you stop it with Ctrl-C:

```shell
java -jar target/dropwizard-dynamodb-startup-lock-sample-0.1.0-SNAPSHOT.jar watch-lock -i 1 config-local.yml
```

With two instances started together (`-Ddw.startupDelay=8s`), it printed this, shortened here. The version changes
every 5 seconds because the holder's heartbeat renews the lease, so a version that stops changing means the holder
has died; the lock becomes available 30 seconds after the last heartbeat:

```
16:00:21  not held
16:00:26  held by startup-lock-sample-pid8645 (lease 30000 ms, version b3dc32e6)
16:00:31  held by startup-lock-sample-pid8645 (lease 30000 ms, version 569a0b51)
16:00:34  not held
16:00:35  held by startup-lock-sample-pid8647 (lease 30000 ms, version f2ac3759)
16:00:36  held by startup-lock-sample-pid8647 (lease 30000 ms, version c41a77ed)
16:00:43  not held
```

It reads only the one row, with a `GetItem`, so it needs no permission to scan the table.

## Things to try

- **A holder that dies without releasing.** Start an instance with a long `-Ddw.startupDelay=120s`, start a second one,
  then `kill -9` the first (use the pid in its owner name, and check it with `ps -p`). The second instance waits for the
  first one's 30-second lease to expire, then takes the lock: in one run, about 27 seconds after the kill. While it
  waits it logs an INFO line when it first finds the lock held, and a WARN if the lock is still held after 30 seconds
  (see "Watching a wait" below).
- **Watching a wait.** Start one instance with `-Ddw.startupDelay=45s`, then another straight away. The second logs
  when it first finds the lock held, and a single warning 30 seconds later, then takes the lock when the first one
  finishes:

  ```
  12:58:57.241 INFO  Startup lock kiwi-startup-lock-sample-localhost is held by startup-lock-sample-pid97678; waiting up to 120s for it to be released
  12:59:27.685 WARN  Startup lock kiwi-startup-lock-sample-localhost is still held by startup-lock-sample-pid97678 after waiting 30s; will keep waiting up to 120s in total
  12:59:38.820 INFO  Acquired startup lock kiwi-startup-lock-sample-localhost as startup-lock-sample-pid97796
  ```

  Both YAML files set the library's logger to INFO so you can see the first line. Services that log only WARN and
  above would see only the warning.
- **Giving up.** Start one instance with `-Ddw.startupDelay=40s` and another with `-Ddw.startupLock.maxWait=5s`. After
  5 seconds the second one logs a warning naming the instance that holds the lock, and then starts without it:
  `Could not acquire startup lock ... within 5 seconds (still held by startup-lock-sample-pid38016); continuing
  startup without it`.
- **DynamoDB down.** Start an instance without starting DynamoDB Local. It logs a warning that the lock service failed
  (the lock client logs its own, long, warning too), and starts anyway, because the lock is advisory.
- **Turning it off.** `-Ddw.startupLock.enabled=false`: no table is needed, no client is built, and DynamoDB is never
  contacted.

## Try it with a real DynamoDB table

Use `config-aws.yml`. It uses the default AWS credentials and region chains (an instance profile, `AWS_PROFILE`,
`AWS_ACCESS_KEY_ID`, and so on). Create the table first, with a String partition key named `key` and no sort key:

```shell
aws dynamodb create-table --table-name startup-locks \
    --attribute-definitions AttributeName=key,AttributeType=S \
    --key-schema AttributeName=key,KeyType=HASH \
    --billing-mode PAY_PER_REQUEST
```

Then start the instances as above, with `config-aws.yml` and no DynamoDB Local; `watch-lock config-aws.yml` works too. The IAM permissions needed are
`dynamodb:GetItem`, `PutItem`, `UpdateItem`, and `DeleteItem` on the table. `config-aws.yml` sets its own `lockKey`, so
that a test does not interfere with real services that share a table; the default key is
`kiwi-startup-lock-<ip address>`.

## How it is wired

See `App.java`. It adds `StartupLockBundle` with the table name defaulted by `withTableNameIfMissing`, an owner name
made from the process id (it cannot include the port, since ports are chosen after the lock is taken), and a client
factory that points at DynamoDB Local when `dynamoDb.endpoint` is set. The factory is a function of the parsed
configuration, so the endpoint and region come straight from the YAML.

The `lockKey` is set in both YAML files because some machines resolve their own name to `127.0.0.1`, and the bundle
refuses to build the default key from a loopback address.
