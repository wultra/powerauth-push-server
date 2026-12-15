# Push Server Administration

PowerAuth Push Server can be administered using a RESTful API.

The RESTful API is documented in [a dedicated chapter](./Push-Server-API.md).

## Administration using Insomnia

Insomnia is an easy to use RESTful API client. You can get Insomnia from [https://insomnia.rest](https://insomnia.rest)

To import the Push Server workspace into Insomnia, create a workspace using menu in the top left corner. Use the `Create Workspace` option and then click `Import/Export`. You can import the workspace with all requests from [provided workspace export file](./data/Push_Server_Insomnia.zip).

All requests which are described below are already prepared in the provided Insomnia worskpace, so you can easily update the JSON requests and execute them.

## Administration using cURL

Curl is a command line HTTP client. You can get cURL from [https://curl.haxx.se](https://curl.haxx.se)

### Retrieve Application List

```sh
curl --request GET \
  --url http://localhost:8080/powerauth-push-server/admin/app/list
```

### Retrieve Unconfigured Application List

```sh
curl --request GET \
  --url http://localhost:8080/powerauth-push-server/admin/app/unconfigured/list
```

### Create an Application

```sh
curl --request POST \
  --url http://localhost:8080/powerauth-push-server/admin/app/create \
  --json '{
  "requestObject": {
    "appId": 1
  }
}'
```

Update the `appId` value with requested PowerAuth application ID. The value `appId` from response object will be used for identification of the Push Server application.

### Get Application Detail

```sh
curl --request POST \
  --url http://localhost:8080/powerauth-push-server/admin/app/detail \
  --json '{
  "requestObject": {
    "appId": 1,
    "includeApns": true,
    "includeFcm": true,
    "includeHms": true
  }
}'
```

Update the `appId` value with requested Push Server application ID.

### Update APNs Configuration

```sh
curl --request POST \
  --url http://localhost:8080/powerauth-push-server/admin/app/apns \
  --json '{
  "requestObject": {
    "appId": 1,
    "bundle": "com.wultra.myApp",
    "keyId": "keyId",
    "teamId": "teamId",
    "privateKeyBase64": "a2V5"
  }
}'
```

Set the `appId` value for Push Server application ID to want to update.

Enter the base64-encoded value of APNs private key into `privateKeyBase64`.

You can encode the file using `base64` command on Mac. You can also use `Certutil.exe` on Windows or OpenSSL on all platforms.

```sh
base64 -i <in-file> -o <outfile>
```

### Remove APNs Configuration

```sh
curl --request DELETE \
  --url http://localhost:8080/powerauth-push-server/admin/app/apns?appId=mobile-app
```

Set the `appId` value for the Push Server application ID you want to update.

### Update FCM Configuration

```sh
curl --request PUT \
  --url http://localhost:8080/powerauth-push-server/admin/app/fcm \
  --json '{
  "requestObject": {
    "appId": 1,
    "projectId": "projectId",
    "privateKeyBase64": "a2V5"
  }
}'
```

Set the `appId` value for Push Server application ID to want to update.

Enter the base64-encoded value of FCM private key into `privateKeyBase64`.

You can encode the file using `base64` command on Mac. You can also use `Certutil.exe` on Windows or OpenSSL on all platforms.

```sh
base64 -i <in-file> -o <outfile>
```

The optional `registrationType` with values `REGISTRATION_TOKEN` (default) or `FID` selects how FCM device identifiers are sent, see [FCM Registration Type](#fcm-registration-type).

### FCM Registration Type

Firebase is replacing FCM registration tokens with Firebase Installation IDs (FID).
Mobile applications register both identifiers using the existing `token` property of the [device registration endpoints](./Push-Server-API.md#create-device).
The FCM HTTP v1 API supports the legacy `token` field and the new `fid` field.
Push Server selects the field according to `registrationType` in the [FCM configuration](#update-fcm-configuration):

- `REGISTRATION_TOKEN` - all identifiers are sent as `token`, including FIDs. This is the default.
- `FID` - all identifiers are sent as `fid`.

During the [FCM transition period](https://firebase.google.com/docs/cloud-messaging/migrate/tokens-to-fids), the legacy `token` field accepts both registration tokens and FIDs.
The default `REGISTRATION_TOKEN` mode therefore allows old and new mobile application versions to run side by side, without inspecting the identifier format or switching the server configuration during the mobile rollout.
Use the `FID` mode only when all supported versions of the application register FIDs.

When the `registrationType` is omitted in the update request, the current setting is preserved.

#### Migrating an Application to FID

1. Upgrade Push Server, including the database migration. Existing applications default to `REGISTRATION_TOKEN`.
2. Release a new mobile application version registering FIDs in the existing `token` property, while old versions keep registering FCM registration tokens. The new version requires:
    - Firebase SDK supporting FID registration, e.g. Android `firebase-messaging` 25.1.0+, Apple `FirebaseMessaging` 12.16.0+, or Flutter `firebase_messaging` 17.0.0+.
    - Enabled FID registration, i.e. `firebase_messaging_installation_id_enabled` set to `true` in the Android manifest and `FirebaseMessagingInstallationIdEnabled` set to `YES` in the iOS `Info.plist`.
    - Registering the FID provided by the registration callback, e.g. `onRegistered`, instead of the registration token.
3. When an application instance is upgraded, it registers its FID and Push Server continues sending messages to it in the `token` field.
    No server-side configuration change is needed while registration tokens and FIDs coexist.
    Registration tokens that are no longer valid are rejected by FCM with `UNREGISTERED` or `INVALID_ARGUMENT` errors and Push Server deletes the affected registrations, as it does for any invalid registration.
    A registration that has been updated with a new identifier meanwhile is kept.
4. When all supported application versions register FIDs and you are ready to stop using the legacy field, switch the application to the `FID` mode:
    ```sh
    curl --request PUT \
      --url http://localhost:8080/powerauth-push-server/admin/app/fcm \
      --json '{
      "requestObject": {
        "appId": "mobile-app",
        "projectId": "projectId",
        "privateKeyBase64": "a2V5",
        "registrationType": "FID"
      }
    }'
    ```
    Remaining registration tokens are then rejected by FCM and deleted.

    <!-- begin box warning -->
    For a switch in either direction (`REGISTRATION_TOKEN` to `FID` or `FID` to `REGISTRATION_TOKEN`), pause push messages and campaigns for the application and wait for all in-flight sends, including asynchronous ones, to finish before updating the configuration.
    After the update, restart every Push Server node, e.g. by a rolling restart, before resuming sends.
    Push clients are cached and only the node handling the update refreshes its cache immediately.
    Other nodes refresh asynchronously and lazily: after `powerauth.push.service.clients.cache.refreshAfterWrite` elapses, the first access can still use the old client while triggering a reload.
    Waiting for the refresh interval is therefore not sufficient.
    In particular, do not resume registration-token traffic after switching back to `REGISTRATION_TOKEN` until every node has restarted: a stale `FID` client can reject valid registration tokens and cause their registrations to be deleted.
    <!-- end -->
5. Follow the Firebase announcements about the deprecation of the `token` field of the FCM HTTP v1 API.

### Remove FCM Configuration

```sh
curl --request DELETE \
  --url http://localhost:8080/powerauth-push-server/admin/app/fcm?appId=mobile-app
```

Set the `appId` value for the Push Server application ID you want to delete.

Removing the FCM configuration preserves the FCM registration type, because the device registrations are kept.

### Update HMS Configuration

```sh
curl --request POST \
  --url http://localhost:8080/powerauth-push-server/admin/app/hms \
  --json '{
  "requestObject": {
    "appId": 1,
    "projectId": "projectId",
    "clientId": "oAuth 2.0 client ID",
    "clientSecret": "oAuth 2.0 client secret"
  }
}'
```

Set the `appId` value for Push Server application ID to want to update.

### Remove HMS Configuration

```sh
curl --request DELETE \
  --url http://localhost:8080/powerauth-push-server/admin/app/hms?appId=mobile-app
```

Set the `appId` value for the Push Server application ID you want to delete.

## Administration using SQL Database

Push server can be also administered by updating the `push_app_credentials` table.

See the [PowerAuth Push Server Database Structure](./Push-Server-Database.md) for more details.
