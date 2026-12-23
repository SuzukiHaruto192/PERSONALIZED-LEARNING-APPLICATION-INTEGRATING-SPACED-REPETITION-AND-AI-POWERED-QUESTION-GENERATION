CREATE TABLE study_plans (
                             id          BIGSERIAL PRIMARY KEY,
                             user_id     BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
                             title       VARCHAR(100) NOT NULL,
                             description VARCHAR(255),
                             end_date    DATE         NOT NULL,
                             is_active   BOOLEAN      NOT NULL DEFAULT TRUE,
                             created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_study_plans_user ON study_plans (user_id, created_at DESC);

CREATE TABLE study_tasks (
                             id               BIGSERIAL PRIMARY KEY,
                             plan_id          BIGINT       NOT NULL REFERENCES study_plans (id) ON DELETE CASCADE,
                             title            VARCHAR(100) NOT NULL,
                             duration_minutes SMALLINT     NOT NULL CHECK (duration_minutes BETWEEN 5 AND 600),
                             days_of_week     VARCHAR(13)  NOT NULL  -- '1,3,5' = T2, T4, T6; 7 = CN
);
CREATE INDEX idx_study_tasks_plan ON study_tasks (plan_id);

CREATE TABLE study_task_days (
                                 task_id      BIGINT  NOT NULL REFERENCES study_tasks (id) ON DELETE CASCADE,
                                 study_date   DATE    NOT NULL,
                                 is_completed BOOLEAN NOT NULL DEFAULT FALSE,
                                 PRIMARY KEY (task_id, study_date)
);