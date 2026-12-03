-- V37 contract, first part (#302): identity is unique in user_social_account only, and the legacy
-- user.external_id is never read for identity. Its UNIQUE kept the subject reserved after the user
-- unlinked it, so that social account could neither log in (no social row) nor sign up again.
-- The column stays NOT NULL and is still written at sign-up; dropping it is a later contract step.
ALTER TABLE user
    DROP INDEX uk_user_external_id;
