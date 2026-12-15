-- Group history identifies the membership a MEMBERSHIP_* change belongs to (US-04-05). MEMBER_USER_ID alone is
-- ambiguous once a user can leave and join the same group again, because each stay is a separate membership.
-- Existing rows are matched to the membership created at the moment of the change, i.e. the joining entries.
-- The column stays nullable in the database: the application requires it for every new membership change,
-- but rows inserted by hand into development databases may have no matching membership.
-- IMPORTANT: Do not modify this migration once it has been applied to a shared database.
ALTER TABLE T_GROUP_HISTORY ADD COLUMN MEMBERSHIP_ID BIGINT;

UPDATE T_GROUP_HISTORY h
SET MEMBERSHIP_ID = (SELECT MIN(m.ID) FROM T_GROUP_MEMBERSHIP m
                     WHERE m.GROUP_ID = h.GROUP_ID AND m.USER_ID = h.MEMBER_USER_ID
                       AND m.CREATED_AT = h.CHANGED_AT)
WHERE h.ATTRIBUTE_NAME IN ('MEMBERSHIP_STATUS', 'MEMBERSHIP_ROLE');

ALTER TABLE T_GROUP_HISTORY ADD CONSTRAINT FK_T_GROUP_HISTORY_MEMBERSHIP
    FOREIGN KEY (MEMBERSHIP_ID) REFERENCES T_GROUP_MEMBERSHIP (ID);

ALTER TABLE T_GROUP_HISTORY ADD CONSTRAINT CK_T_GROUP_HISTORY_MEMBERSHIP
    CHECK (MEMBERSHIP_ID IS NULL OR ATTRIBUTE_NAME IN ('MEMBERSHIP_STATUS', 'MEMBERSHIP_ROLE'));

CREATE INDEX IX_T_GROUP_HISTORY_MEMBERSHIP ON T_GROUP_HISTORY (MEMBERSHIP_ID);
