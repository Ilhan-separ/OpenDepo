-- SPDX-License-Identifier: MIT
-- Identity-owned user profile linked to an OIDC issuer and subject.
CREATE TABLE app_user
(
    id           UUID        NOT NULL,
    issuer       TEXT        NOT NULL,
    subject      TEXT        NOT NULL,
    email        TEXT        NOT NULL,
    display_name TEXT        NOT NULL,
    status       VARCHAR(20) NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL,
    updated_at   TIMESTAMPTZ NOT NULL,
    version      BIGINT      NOT NULL DEFAULT 0,
    CONSTRAINT app_user_pkey PRIMARY KEY (id),
    CONSTRAINT app_user_issuer_subject_key UNIQUE (issuer, subject),
    CONSTRAINT app_user_status_check CHECK (status IN ('ACTIVE', 'DISABLED'))
);

CREATE UNIQUE INDEX app_user_issuer_email_unique_idx ON app_user (issuer, lower(email));
