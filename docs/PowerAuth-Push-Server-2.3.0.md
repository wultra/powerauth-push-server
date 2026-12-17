# Migration from 2.2.x to 2.3.x

This guide contains instructions for migration from PowerAuth Push Server version `2.2.x` to version `2.3.x`.

## Database Changes

For convenience, you can use liquibase for your database migration.

If you prefer to make manual DB schema changes, please use the following SQL scripts:

- [PostgreSQL script](./sql/postgresql/migration_2.2.0_2.3.0.sql)
- [Oracle script](./sql/oracle/migration_2.2.0_2.3.0.sql)
- [MSSQL script](./sql/mssql/migration_2.2.0_2.3.0.sql)


### FCM Registration Type

To support Firebase Installation IDs (FID), the column `fcm_registration_type` has been added into the table `push_app_credentials`.
Existing applications are set to `REGISTRATION_TOKEN`: all device identifiers are sent in the legacy `token` field, without format detection.
During the FCM transition period, this field accepts both registration tokens and FIDs, so old and new mobile application versions may coexist without a server-side switch.
Switch the application to `FID` only when all supported versions register FIDs.
See [Migrating an Application to FID](./Push-Server-Administration.md#migrating-an-application-to-fid).


### Push Message External ID

The column `external_message_id` and the index `push_message_external_message_id_idx` are added to the table `push_message`. The column stores the optional `externalMessageId` of the sent message, existing records keep `NULL`.


## API Changes

The request of `POST` / `PUT` `/admin/app/fcm` contains a new optional property `registrationType` with values `REGISTRATION_TOKEN` or `FID`.
When it is omitted, the current setting is preserved.

The response of `POST /admin/app/detail` contains a new property `fcmRegistrationType` when `includeFcm` is requested.

The Java model class `UpdateFcmRequest` has a new property `registrationType`, so its all-arguments constructor has changed.
Use the builder or setters instead of the three-argument constructor.


## Push Message Send Response

The response of `POST /push/message/send` and `POST /push/message/batch/send` (`SYNCHRONOUS` mode) now contains the `messages` list with the result of each individual message. The existing `apns`, `fcm` and `hms` counters are unchanged.

The request message accepts a new optional `externalMessageId`, which is returned in the corresponding item of `messages` so that the caller can identify the message. The value is also stored in the database together with the sent message.

```json
"messages": [
  {
    "externalMessageId": "msg-001",
    "status": "sent",
    "devices": [ { "platform": "fcm", "status": "sent", "providerMessageId": "projects/my-project/messages/0:1700000000000000%31bd1c96f9fd7ecd" } ]
  },
  {
    "externalMessageId": "msg-002",
    "status": "failed",
    "error": { "source": "apns", "code": "BadDeviceToken" },
    "devices": [ { "platform": "apns", "status": "failed", "error": { "source": "apns", "code": "BadDeviceToken" } } ]
  }
]
```

Each item of `messages` contains `devices` with the result of every device the message was sent to (`platform`, `status`, `providerMessageId` provided by APNs / FCM / HMS, and `error` for failed ones). The message `status` is `sent` when at least one device accepted the message, otherwise the message `error` summarizes the failure: it is the `error` of the first device in `devices` (ordered by device registration), or `NO_DEVICE` when the user has no device. The `apns`, `fcm` and `hms` counters are unchanged, see [Send Message](./Push-Server-API.md#send-message) for how they relate to `messages`.

Clients that do not know the new field can ignore it. Clients using strict deserialization of the response, or `powerauth-push-model` older than `2.3.0`, may need to be updated.

See [Send Message](./Push-Server-API.md#send-message) for details.


## Dependency Updates

### Docker Base Image

The Docker images are based on the updated Wultra base images `jre-semeru-25-liquibase-4_10` and `jre-semeru-25_9` with glibc security fixes. The new base image sets the JVM DNS cache TTL (`networkaddress.cache.ttl`) to 30 seconds, so DNS changes are picked up within 30 seconds. No action is required.

### JDBC Drivers

The Docker images bundle updated JDBC drivers:

| Database | Driver | Version |
|---|---|---|
| PostgreSQL | `org.postgresql:postgresql` | 42.7.15 |
| Microsoft SQL Server | `com.microsoft.sqlserver:mssql-jdbc` | 13.6.3 |
| Oracle | `com.oracle.database.jdbc:ojdbc11` | 23.26.4 |

#### PostgreSQL: `ssl` Connection Property

<!-- begin box warning -->
**Breaking change:** when the JDBC URL does not set `sslmode`, the `ssl` property now accepts only `true`, `false` or an empty value (case-insensitive). Any other value, for example `ssl=1`, `ssl=on`, `ssl=require` or `ssl=verify-full`, makes the connection fail with `Invalid ssl value` (SQLState `08001`). Previously, such values were silently treated as `sslmode=prefer`.
<!-- end -->

If your datasource URL sets `ssl` to any other value, replace it with `sslmode`:

```
jdbc:postgresql://host:5432/db?sslmode=require
```

URLs that already use `sslmode` are not affected.

#### Microsoft SQL Server: Direct Batch Execution

This applies if your JDBC URL sets `prepareMethod=none` or `scopeTempTablesToConnection` (when it selects direct execution); the default `prepexec` is not affected. With direct execution, `executeBatch()` now returns the real update counts instead of `1` for every successful entry, failures are reported as `BatchUpdateException` and batch entries returning a result set are rejected. Verify your batch operations if you use this setting.


#### Microsoft SQL Server: `setObject` Parameter Length

When the `setObject` method is called with an explicit parameter length and the value is longer than that length, the driver now throws an exception instead of silently truncating the data. If you have custom code or extensions that rely on the implicit truncation, specify a length that is large enough for the actual value.
