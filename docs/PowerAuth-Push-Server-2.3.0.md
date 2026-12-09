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
Existing applications are set to `REGISTRATION_TOKEN`, so the behavior does not change.

Switching an application to `FID` requires a coordinated cutover with the mobile application, see [FCM Registration Type](./Push-Server-Administration.md#fcm-registration-type).


## API Changes

The request of `POST` / `PUT` `/admin/app/fcm` contains a new optional property `registrationType` with values `REGISTRATION_TOKEN` or `FID`.
When it is omitted, the current setting is preserved.

The response of `POST /admin/app/detail` contains a new property `fcmRegistrationType` when `includeFcm` is requested.

The Java model class `UpdateFcmRequest` has a new property `registrationType`, so its all-arguments constructor has changed.
Use the builder or setters instead of the three-argument constructor.
