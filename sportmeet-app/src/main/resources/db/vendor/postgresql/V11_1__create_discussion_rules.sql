-- Discussion rules enforced by PostgreSQL partial unique indexes.
-- H2 (automated tests) cannot create partial indexes; see db/vendor/h2/V11_1__create_discussion_rules.sql.
-- IMPORTANT: Do not modify this migration once it has been applied to a shared database.

-- An event or a group has at most one valid discussion.
CREATE UNIQUE INDEX UQ_T_DISCUSSION_EVENT ON T_DISCUSSION (EVENT_ID) WHERE EVENT_ID IS NOT NULL AND VALID;
CREATE UNIQUE INDEX UQ_T_DISCUSSION_GROUP ON T_DISCUSSION (GROUP_ID) WHERE GROUP_ID IS NOT NULL AND VALID;
