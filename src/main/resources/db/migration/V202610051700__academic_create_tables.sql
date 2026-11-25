-- Módulo academic (Estrutura Acadêmica): IES, pró-reitorias, CA, cursos e docentes.
-- GES-05 · RNF026 · D07 (sem exclusão) · D16 (sem FK para outros módulos) · D19 (coordenador opcional) · D21 (ids uuid).
-- A coluna changed_by_account_id guarda só o id de outro módulo (identity), sem FK.

-- ---------------------------------------------------------------- IES (RF004 a RF008)
CREATE TABLE academic_institution (
                                      id            uuid         NOT NULL,
                                      acronym       varchar(20)  NOT NULL,
                                      name          varchar(150) NOT NULL,
                                      central_email varchar(254) NOT NULL,
                                      central_phone varchar(20)  NOT NULL,
                                      registered_at date         NOT NULL,
                                      status        varchar(10)  NOT NULL,
                                      CONSTRAINT pk_academic_institution PRIMARY KEY (id),
                                      CONSTRAINT uq_academic_institution_acronym UNIQUE (acronym),
                                      CONSTRAINT ck_academic_institution_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

-- Reitor: histórico de nomeações; o vigente é o que não tem data de fim (RN001).
CREATE TABLE academic_rector (
                                 id             uuid         NOT NULL,
                                 institution_id uuid         NOT NULL,
                                 name           varchar(150) NOT NULL,
                                 started_at     date         NOT NULL,
                                 ended_at       date,
                                 CONSTRAINT pk_academic_rector PRIMARY KEY (id),
                                 CONSTRAINT fk_academic_rector_institution FOREIGN KEY (institution_id) REFERENCES academic_institution (id),
                                 CONSTRAINT ck_academic_rector_period CHECK (ended_at IS NULL OR ended_at >= started_at)
);
CREATE UNIQUE INDEX uq_academic_rector_current ON academic_rector (institution_id) WHERE ended_at IS NULL;

CREATE TABLE academic_pro_rectorate (
                                        id             uuid         NOT NULL,
                                        institution_id uuid         NOT NULL,
                                        name           varchar(150) NOT NULL,
                                        status         varchar(10)  NOT NULL,
                                        CONSTRAINT pk_academic_pro_rectorate PRIMARY KEY (id),
                                        CONSTRAINT fk_academic_pro_rectorate_institution FOREIGN KEY (institution_id) REFERENCES academic_institution (id),
                                        CONSTRAINT uq_academic_pro_rectorate_name UNIQUE (institution_id, name),
                                        CONSTRAINT ck_academic_pro_rectorate_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

-- Nomeação do pró-reitor: uma vigente por pró-reitoria (RN002).
CREATE TABLE academic_pro_rectorate_appointment (
                                                    id               uuid         NOT NULL,
                                                    pro_rectorate_id uuid         NOT NULL,
                                                    pro_rector_name  varchar(150) NOT NULL,
                                                    started_at       date         NOT NULL,
                                                    ended_at         date,
                                                    CONSTRAINT pk_academic_pro_rectorate_appointment PRIMARY KEY (id),
                                                    CONSTRAINT fk_academic_pro_rectorate_appointment_pro_rectorate FOREIGN KEY (pro_rectorate_id) REFERENCES academic_pro_rectorate (id),
                                                    CONSTRAINT ck_academic_pro_rectorate_appointment_period CHECK (ended_at IS NULL OR ended_at >= started_at)
);
CREATE UNIQUE INDEX uq_academic_pro_rectorate_appointment_current
    ON academic_pro_rectorate_appointment (pro_rectorate_id) WHERE ended_at IS NULL;

-- ---------------------------------------------------------------- Centro Acadêmico (RF009 a RF011)
CREATE TABLE academic_center (
                                 id             uuid         NOT NULL,
                                 institution_id uuid         NOT NULL,                       -- RN003
                                 name           varchar(150) NOT NULL,
                                 central_email  varchar(254) NOT NULL,
                                 central_phone  varchar(20)  NOT NULL,
                                 registered_at  date         NOT NULL,
                                 status         varchar(10)  NOT NULL,
                                 CONSTRAINT pk_academic_center PRIMARY KEY (id),
                                 CONSTRAINT fk_academic_center_institution FOREIGN KEY (institution_id) REFERENCES academic_institution (id),
                                 CONSTRAINT uq_academic_center_name UNIQUE (institution_id, name),
                                 CONSTRAINT ck_academic_center_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

-- ---------------------------------------------------------------- Docente (RF015 a RF018)
CREATE TABLE academic_professor (
                                    id                  uuid         NOT NULL,
                                    registration_number varchar(30)  NOT NULL,
                                    full_name           varchar(150) NOT NULL,
                                    email               varchar(254) NOT NULL,
                                    phone               varchar(20)  NOT NULL,
                                    center_id           uuid         NOT NULL,                  -- RN006
                                    registered_at       date         NOT NULL,
                                    status              varchar(10)  NOT NULL,
                                    CONSTRAINT pk_academic_professor PRIMARY KEY (id),
                                    CONSTRAINT fk_academic_professor_center FOREIGN KEY (center_id) REFERENCES academic_center (id),
                                    CONSTRAINT uq_academic_professor_registration_number UNIQUE (registration_number),
                                    CONSTRAINT ck_academic_professor_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);
-- O e-mail é o login da conta (RN027): único sem diferenciar maiúsculas de minúsculas.
CREATE UNIQUE INDEX uq_academic_professor_email ON academic_professor (lower(email));
CREATE INDEX ix_academic_professor_center_id ON academic_professor (center_id);

-- Histórico de situação do docente (RN009, RF018). O administrador é só um id de identity, sem FK (D16).
CREATE TABLE academic_professor_status_history (
                                                   id                    uuid         NOT NULL,
                                                   professor_id          uuid         NOT NULL,
                                                   status                varchar(10)  NOT NULL,
                                                   reason                varchar(500) NOT NULL,
                                                   changed_at            timestamptz  NOT NULL,
                                                   changed_by_account_id uuid         NOT NULL,
                                                   CONSTRAINT pk_academic_professor_status_history PRIMARY KEY (id),
                                                   CONSTRAINT fk_academic_professor_status_history_professor FOREIGN KEY (professor_id) REFERENCES academic_professor (id),
                                                   CONSTRAINT ck_academic_professor_status_history_status CHECK (status IN ('ACTIVE', 'INACTIVE')),
                                                   CONSTRAINT ck_academic_professor_status_history_reason CHECK (length(btrim(reason)) > 0)
);
CREATE INDEX ix_academic_professor_status_history_professor_id ON academic_professor_status_history (professor_id);

-- Coordenador do CA: opcional no cadastro e definido depois (D19); no máximo um vigente (RN004).
CREATE TABLE academic_center_coordinator (
                                             id           uuid NOT NULL,
                                             center_id    uuid NOT NULL,
                                             professor_id uuid NOT NULL,
                                             started_at   date NOT NULL,
                                             ended_at     date,
                                             CONSTRAINT pk_academic_center_coordinator PRIMARY KEY (id),
                                             CONSTRAINT fk_academic_center_coordinator_center FOREIGN KEY (center_id) REFERENCES academic_center (id),
                                             CONSTRAINT fk_academic_center_coordinator_professor FOREIGN KEY (professor_id) REFERENCES academic_professor (id),
                                             CONSTRAINT ck_academic_center_coordinator_period CHECK (ended_at IS NULL OR ended_at >= started_at)
);
CREATE UNIQUE INDEX uq_academic_center_coordinator_current ON academic_center_coordinator (center_id) WHERE ended_at IS NULL;

-- ---------------------------------------------------------------- Turno e Curso (RF012 a RF014)
-- Turnos são uma lista configurável (Documento de Requisitos, Seção 6, item 6).
CREATE TABLE academic_shift (
                                id     uuid        NOT NULL,
                                name   varchar(50) NOT NULL,
                                status varchar(10) NOT NULL,
                                CONSTRAINT pk_academic_shift PRIMARY KEY (id),
                                CONSTRAINT uq_academic_shift_name UNIQUE (name),
                                CONSTRAINT ck_academic_shift_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

CREATE TABLE academic_course (
                                 id            uuid         NOT NULL,
                                 center_id     uuid         NOT NULL,                        -- RN005
                                 acronym       varchar(20)  NOT NULL,
                                 description   varchar(200) NOT NULL,
                                 registered_at date         NOT NULL,
                                 status        varchar(10)  NOT NULL,
                                 CONSTRAINT pk_academic_course PRIMARY KEY (id),
                                 CONSTRAINT fk_academic_course_center FOREIGN KEY (center_id) REFERENCES academic_center (id),
                                 CONSTRAINT uq_academic_course_acronym UNIQUE (center_id, acronym),
                                 CONSTRAINT ck_academic_course_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);
CREATE INDEX ix_academic_course_center_id ON academic_course (center_id);

CREATE TABLE academic_course_shift (
                                       course_id uuid NOT NULL,
                                       shift_id  uuid NOT NULL,
                                       CONSTRAINT pk_academic_course_shift PRIMARY KEY (course_id, shift_id),
                                       CONSTRAINT fk_academic_course_shift_course FOREIGN KEY (course_id) REFERENCES academic_course (id),
                                       CONSTRAINT fk_academic_course_shift_shift FOREIGN KEY (shift_id) REFERENCES academic_shift (id)
);

-- Coordenador do curso: mesma regra do CA (D19, RF012).
CREATE TABLE academic_course_coordinator (
                                             id           uuid NOT NULL,
                                             course_id    uuid NOT NULL,
                                             professor_id uuid NOT NULL,
                                             started_at   date NOT NULL,
                                             ended_at     date,
                                             CONSTRAINT pk_academic_course_coordinator PRIMARY KEY (id),
                                             CONSTRAINT fk_academic_course_coordinator_course FOREIGN KEY (course_id) REFERENCES academic_course (id),
                                             CONSTRAINT fk_academic_course_coordinator_professor FOREIGN KEY (professor_id) REFERENCES academic_professor (id),
                                             CONSTRAINT ck_academic_course_coordinator_period CHECK (ended_at IS NULL OR ended_at >= started_at)
);
CREATE UNIQUE INDEX uq_academic_course_coordinator_current ON academic_course_coordinator (course_id) WHERE ended_at IS NULL;