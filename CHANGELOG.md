# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).


## [Unreleased]

### Changed

- Updated Spring Boot to 4.2.x
- Replaced the `swagger-annotations-jakarta` dependency with `swagger-annotations` 3.0.0, which also changes the transitive dependencies of the model and client libraries


## [2.3.0] - 2026-12-23

### Added

- Added support for migrating from FCM registration tokens to Firebase Installation IDs (FID) using the legacy `token` field by default and an optional per-application FID mode [(#1198)](https://github.com/wultra/powerauth-push-server/issues/1198)
- Added optional `externalMessageId` to `PushMessage` and per-message results (`messages`) to the push message send response, `externalMessageId` is stored with the message in the `push_message` table [(#1201)](https://github.com/wultra/powerauth-push-server/issues/1201)
- Added per-device results (`devices`) with the provider message ID to each item of `messages` in the push message send response [(#1208)](https://github.com/wultra/powerauth-push-server/issues/1208)

### Changed

- Updated the Docker base images to `jre-semeru-25-liquibase-4_10` and `jre-semeru-25_9` with glibc security fixes and the JVM DNS cache TTL set to 30 seconds
- Updated the JDBC drivers bundled in the Docker images: PostgreSQL 42.7.15, Microsoft SQL Server 13.6.3 and Oracle 23.26.4; the PostgreSQL `ssl` property now accepts only `true`, `false` or an empty value, see the migration guide

### Fixed

- Fixed FCM errors without FCM specific details (e.g. `PERMISSION_DENIED`) being counted as `pending` in the send response, and described the send response (`messages`, `devices`) in the OpenAPI schema [(#1214)](https://github.com/wultra/powerauth-push-server/issues/1214)
- Fixed build time in `/actuator/info` showing `1980-02-01` when built with Maven 3.10 or newer [(#1188)](https://github.com/wultra/powerauth-push-server/issues/1188)
- Fixed `PushServerClient` APNs, FCM and HMS credential removal failing with `404` due to encoded `appId` query parameter [(#1186)](https://github.com/wultra/powerauth-push-server/issues/1186)


## [2.2.0] - 2026-07-20

### Added

- Added JSON structured logging foundation [(#1103)](https://github.com/wultra/powerauth-push-server/issues/1103)
- Added Artifact Signing documentation [(#1126)](https://github.com/wultra/powerauth-push-server/pull/1126)


### Changed

- Migrated to Spring Boot 4 and Jackson 3 [(#1133)](https://github.com/wultra/powerauth-push-server/issues/1133)
- Updated Spring Boot to 4.0.7 [(#1149)](https://github.com/wultra/powerauth-push-server/issues/1149)
- Upgraded Docker base image to OpenJDK 25 [(#1140)](https://github.com/wultra/powerauth-push-server/issues/1140)
- Swapped Docker images to use Wultra base images for JRE and Liquibase [(#1158)](https://github.com/wultra/powerauth-push-server/issues/1158)


### Fixed

- Registered Lombok annotation processor [(#1135)](https://github.com/wultra/powerauth-push-server/issues/1135)

[unreleased]: https://github.com/wultra/powerauth-push-server/compare/2.3.0...HEAD
[2.3.0]: https://github.com/wultra/powerauth-push-server/compare/2.2.0...2.3.0
[2.2.0]: https://github.com/wultra/powerauth-push-server/compare/2.1.0...2.2.0
