# Migration from 2.2.x to 2.3.x

## Database Changes

The column `external_message_id` and the index `push_message_external_message_id_idx` are added to the table `push_message`. The column stores the optional `externalMessageId` of the sent message, existing records keep `NULL`.

For convenience, you can use liquibase for your database migration.

If you prefer to make manual DB schema changes, please use the following SQL scripts:

- [PostgreSQL script](./sql/postgresql/migration_2.2.0_2.3.0.sql)
- [Oracle script](./sql/oracle/migration_2.2.0_2.3.0.sql)
- [MSSQL script](./sql/mssql/migration_2.2.0_2.3.0.sql)

No configuration changes are necessary for update of Push Server version from `2.2.x` to `2.3.0`.


## Push Message Send Response

The response of `POST /push/message/send` and `POST /push/message/batch/send` (`SYNCHRONOUS` mode) now contains the `messages` list with the result of each individual message. The existing `apns`, `fcm` and `hms` counters are unchanged.

The request message accepts a new optional `externalMessageId`, which is returned in the corresponding item of `messages` so that the caller can identify the message. The value is also stored in the database together with the sent message.

```json
"messages": [
  { "externalMessageId": "msg-001", "status": "sent" },
  { "externalMessageId": "msg-002", "status": "failed", "error": { "source": "apns", "code": "BadDeviceToken" } }
]
```

Clients that do not know the new field can ignore it. Clients using strict deserialization of the response, or `powerauth-push-model` older than `2.3.0`, may need to be updated.

See [Send Message](./Push-Server-API.md#send-message) for details.
