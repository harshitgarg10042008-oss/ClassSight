-- B3 fix: Hibernate ddl-auto=validate expects VARCHAR for String fields;
-- V27 created the sha256 columns as CHAR(64) (bpchar). Convert to VARCHAR(64).
-- Values are exactly 64-char SHA-256 hex, so the type change is lossless.

ALTER TABLE public.student_face_embeddings
    ALTER COLUMN embedding_sha256 TYPE VARCHAR(64);

ALTER TABLE public.students
    ALTER COLUMN face_embedding_sha256 TYPE VARCHAR(64);
