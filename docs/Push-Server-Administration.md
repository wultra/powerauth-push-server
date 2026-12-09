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
curl --request POST \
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

The optional `registrationType` with values `REGISTRATION_TOKEN` (default) or `FID` selects the type of FCM device identifier, see [FCM Registration Type](#fcm-registration-type).

### FCM Registration Type

Firebase is replacing FCM registration tokens with Firebase Installation IDs (FID).
Push Server supports both identifiers, but exactly one type per application, configured by `registrationType` in the [FCM configuration](#update-fcm-configuration):

- `REGISTRATION_TOKEN` - device `token` values are FCM registration tokens, sent in the `token` field of FCM messages. This is the default.
- `FID` - device `token` values are Firebase Installation IDs, sent in the `fid` field of FCM messages.

Push Server does not detect the identifier type, does not retry with the other type, and does not migrate or delete registrations when the configuration changes.
Mixing both identifier types within one application is not supported.
When the `registrationType` is omitted in the update request, the current setting is preserved.

#### Switching an Application to FID

Switching an application is a coordinated cutover. Registrations of the old type stop receiving notifications until the devices register anew.

1. Upgrade Push Server, including the database migration. All applications stay in the `REGISTRATION_TOKEN` mode.
2. Prepare a mobile application version that registers FIDs using the existing [device registration endpoints](./Push-Server-API.md#create-device), and make sure old application versions stop registering registration tokens.
3. Pause sending push messages and campaigns for the application and wait until the messages being sent, including asynchronous ones, are finished.
4. Switch the configuration:
    ```sh
    curl --request POST \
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
    If you change the database directly, update `timestamp_last_updated` as well.
5. Restart all Push Server nodes, e.g. by a rolling restart.
    Push clients are cached and only the node handling the request refreshes its cache immediately.
    Other nodes refresh the cache lazily: after `powerauth.push.service.clients.cache.refreshAfterWrite` elapses, the first access still uses the old client and only triggers the reload.
    Waiting for the refresh interval is therefore not sufficient.
6. Optionally, clean up the old registrations manually, see below.
7. Let the devices register FIDs and resume sending.

Push messages sent to the old registration tokens after the switch fail.
FCM reports such failures with `UNREGISTERED` or `INVALID_ARGUMENT` errors and Push Server deletes the affected registrations, as it does for any invalid registration.
A registration that has been updated with a new identifier meanwhile is kept.
There is no other automatic cleanup.

Rollback to `REGISTRATION_TOKEN` is the same procedure in the opposite direction.

#### Manual Cleanup of Old Registrations

Run the cleanup after the configuration switch and before the devices start registering FIDs, otherwise you delete the new registrations as well.
Restrict the cleanup to FCM registrations of the affected application; never delete registrations of other platforms or applications.
Back up the data first.

```sql
-- Preview the affected registrations
SELECT COUNT(*) FROM push_device_registration
WHERE app_id = (SELECT id FROM push_app_credentials WHERE app_id = 'mobile-app')
  AND platform IN ('fcm', 'android');

-- Delete the affected registrations
DELETE FROM push_device_registration
WHERE app_id = (SELECT id FROM push_app_credentials WHERE app_id = 'mobile-app')
  AND platform IN ('fcm', 'android');
```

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
