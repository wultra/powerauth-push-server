-- Changeset powerauth-push-server/2.3.x/20261208-fcm-registration-type.xml::1::Lubos Racansky
-- Add column fcm_registration_type to push_app_credentials table
ALTER TABLE push_app_credentials ADD fcm_registration_type varchar(32) CONSTRAINT DF_push_app_credentials_fcm_registration_type DEFAULT 'REGISTRATION_TOKEN' NOT NULL;
GO
