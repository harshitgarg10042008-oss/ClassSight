-- B3 part 1: encryption at rest for face embeddings (AES-256-GCM envelope).
-- Plaintext columns are kept (nullable) during the transition; the
-- EmbeddingEncryptionBackfill runner encrypts + verifies + NULLs them per row.
-- A later stage may DROP the plaintext columns once backfill is confirmed.

ALTER TABLE student_face_embeddings
    ADD COLUMN IF NOT EXISTS embedding_ciphertext BYTEA,
    ADD COLUMN IF NOT EXISTS embedding_nonce       BYTEA,
    ADD COLUMN IF NOT EXISTS embedding_key_id      VARCHAR(64),
    ADD COLUMN IF NOT EXISTS embedding_sha256      CHAR(64);

ALTER TABLE student_face_embeddings
    ALTER COLUMN embedding DROP NOT NULL;

ALTER TABLE students
    ADD COLUMN IF NOT EXISTS face_embedding_ciphertext BYTEA,
    ADD COLUMN IF NOT EXISTS face_embedding_nonce       BYTEA,
    ADD COLUMN IF NOT EXISTS face_embedding_key_id      VARCHAR(64),
    ADD COLUMN IF NOT EXISTS face_embedding_sha256      CHAR(64);
-- students.face_embedding already nullable; new writes store NULL plaintext.
