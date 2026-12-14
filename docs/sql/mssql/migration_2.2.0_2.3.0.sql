-- Changeset powerauth-push-server/2.3.x/20261208-push-message-external-message-id.xml::1::Lubos Racansky
-- Add column external_message_id to push_message table
ALTER TABLE push_message ADD external_message_id VARCHAR(256);
GO

-- Changeset powerauth-push-server/2.3.x/20261208-push-message-external-message-id.xml::2::Lubos Racansky
-- Add index on external_message_id column of push_message table
CREATE INDEX push_message_external_message_id_idx ON push_message (external_message_id);
GO

-- Changeset powerauth-push-server/2.3.x/20261214-fcm-registration-type.xml::1::Lubos Racansky
-- Add column fcm_registration_type to push_app_credentials table
ALTER TABLE push_app_credentials ADD fcm_registration_type varchar(32) CONSTRAINT DF_push_app_credentials_fcm_registration_type DEFAULT 'AUTO' NOT NULL;
GO

-- Changeset powerauth-push-server/2.3.x/20261214-fcm-registration-type.xml::2::Lubos Racansky
-- Convert legacy fcm_registration_type value REGISTRATION_TOKEN to AUTO
UPDATE push_app_credentials SET fcm_registration_type = 'AUTO' WHERE fcm_registration_type = 'REGISTRATION_TOKEN';
GO
