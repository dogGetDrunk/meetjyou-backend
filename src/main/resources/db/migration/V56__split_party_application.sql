-- Join applications move out of user_party into party_application (one row per application);
-- user_party keeps memberships only (JOINED, LEFT, BANNED) and joined_at becomes the join time.
-- MySQL DDL commits implicitly, so every step can run again after a partial failure
-- (flyway repair, then redeploy): the copies skip rows already copied, the delete runs only
-- after the copy, and the column drop is one atomic statement at the end.

CREATE TABLE IF NOT EXISTS party_application
(
    id                BIGINT AUTO_INCREMENT PRIMARY KEY,
    party_id          INT          NOT NULL,
    applicant_id      INT          NOT NULL,
    status            VARCHAR(10)  NOT NULL,
    note              VARCHAR(500) NULL,
    applied_at        TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    status_changed_at TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    host_read         BOOLEAN      NOT NULL DEFAULT TRUE,
    applicant_read    BOOLEAN      NOT NULL DEFAULT TRUE,
    CONSTRAINT fk_party_application_party FOREIGN KEY (party_id) REFERENCES party (id),
    CONSTRAINT fk_party_application_applicant FOREIGN KEY (applicant_id) REFERENCES user (id),
    INDEX idx_party_application_party_status (party_id, status),
    INDEX idx_party_application_applicant_party (applicant_id, party_id)
);

-- Open and rejected applications.
INSERT INTO party_application
    (party_id, applicant_id, status, note, applied_at, status_changed_at, host_read, applicant_read)
SELECT up.party_id, up.user_id, up.member_status, up.application_note, up.joined_at,
       up.status_changed_at, up.host_read, up.applicant_read
FROM user_party up
WHERE up.member_status IN ('PENDING', 'REJECTED')
  AND NOT EXISTS (SELECT 1
                  FROM party_application pa
                  WHERE pa.party_id = up.party_id
                    AND pa.applicant_id = up.user_id
                    AND pa.status = up.member_status);

-- Members joined through an application, so the sent-applications list and appliedAt keep them.
INSERT INTO party_application
    (party_id, applicant_id, status, note, applied_at, status_changed_at, host_read, applicant_read)
SELECT up.party_id, up.user_id, 'ACCEPTED', up.application_note, up.joined_at,
       up.status_changed_at, TRUE, up.applicant_read
FROM user_party up
WHERE up.role = 'MEMBER'
  AND up.member_status IN ('JOINED', 'LEFT', 'BANNED')
  AND NOT EXISTS (SELECT 1
                  FROM party_application pa
                  WHERE pa.party_id = up.party_id
                    AND pa.applicant_id = up.user_id
                    AND pa.status = 'ACCEPTED');

-- joined_at held the application time; a current member's status_changed_at is its acceptance time.
UPDATE user_party
SET joined_at = status_changed_at
WHERE member_status = 'JOINED'
  AND role = 'MEMBER';

DELETE
FROM user_party
WHERE member_status IN ('PENDING', 'REJECTED');

ALTER TABLE user_party
    DROP COLUMN application_note,
    DROP COLUMN host_read,
    DROP COLUMN applicant_read;
