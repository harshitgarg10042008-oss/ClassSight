-- Load-test seed (RTC_ prefix). Creates one tenant, one teacher, 84 sections
-- with assignments and 5 students each. Idempotent-ish: safe to re-run after
-- cleanup (cleanup.sql removes RTC_ rows).
BEGIN;

INSERT INTO tenants (name, slug, status, plan_key, created_at, updated_at)
SELECT 'RTC Load College', 'rtc-load', 'ACTIVE', 'advanced', now(), now()
WHERE NOT EXISTS (SELECT 1 FROM tenants WHERE slug = 'rtc-load');

-- bcrypt hash of 'LoadTest#123' ($2b$ accepted by Spring BCryptPasswordEncoder)
INSERT INTO users (username, email, password, full_name, role, enabled, email_verified,
                   must_change_password, failed_login_count, tenant_id, created_at, updated_at)
SELECT 'rtc_teacher', 'rtc_teacher@load.test',
       '$2b$12$XHRPX1MC3zufbabr0ZuNUeHvbiknbAQZct6u.WzFbDTXMUvd.Nf/W',
       'RTC Load Teacher', 'TEACHER', true, true, false, 0, t.id, now(), now()
FROM tenants t WHERE t.slug = 'rtc-load'
  AND NOT EXISTS (SELECT 1 FROM users WHERE username = 'rtc_teacher');

INSERT INTO users (username, email, password, full_name, role, enabled, email_verified,
                   must_change_password, failed_login_count, tenant_id, created_at, updated_at)
SELECT 'rtc_admin', 'rtc_admin@load.test',
       '$2b$12$XHRPX1MC3zufbabr0ZuNUeHvbiknbAQZct6u.WzFbDTXMUvd.Nf/W',
       'RTC Load Admin', 'INSTITUTION_ADMIN', true, true, false, 0, t.id, now(), now()
FROM tenants t WHERE t.slug = 'rtc-load'
  AND NOT EXISTS (SELECT 1 FROM users WHERE username = 'rtc_admin');

INSERT INTO rooms (name, building, floor, capacity, active, tenant_id, created_at, updated_at)
SELECT 'RTC Room 1', 'RTC Building', 1, 60, true, t.id, now(), now()
FROM tenants t WHERE t.slug = 'rtc-load'
  AND NOT EXISTS (SELECT 1 FROM rooms WHERE name = 'RTC Room 1' AND tenant_id = t.id);

INSERT INTO cameras (name, status, room_id, tenant_id, created_at, updated_at)
SELECT 'RTC Camera 1', 'ONLINE', r.id, r.tenant_id, now(), now()
FROM rooms r JOIN tenants t ON t.id = r.tenant_id
WHERE r.name = 'RTC Room 1' AND t.slug = 'rtc-load'
  AND NOT EXISTS (SELECT 1 FROM cameras WHERE name = 'RTC Camera 1' AND tenant_id = r.tenant_id);

INSERT INTO subjects (code, name, description, active, tenant_id, created_at, updated_at)
SELECT 'RTC101', 'RTC Load Subject', 'load test', true, t.id, now(), now()
FROM tenants t WHERE t.slug = 'rtc-load'
  AND NOT EXISTS (SELECT 1 FROM subjects WHERE code = 'RTC101' AND tenant_id = t.id);

-- 84 sections
INSERT INTO class_sections (name, academic_year, active, tenant_id, created_at, updated_at)
SELECT 'RTC_SEC_' || g, 2026, true, t.id, now(), now()
FROM tenants t, generate_series(1, 84) g
WHERE t.slug = 'rtc-load'
  AND NOT EXISTS (SELECT 1 FROM class_sections cs WHERE cs.name = 'RTC_SEC_' || g AND cs.tenant_id = t.id);

-- 84 assignments (teacher x subject x section)
INSERT INTO faculty_subject_assignments (faculty_id, subject_id, class_section_id, active, tenant_id, created_at, updated_at)
SELECT u.id, s.id, cs.id, true, t.id, now(), now()
FROM tenants t
JOIN users u ON u.username = 'rtc_teacher' AND u.tenant_id = t.id
JOIN subjects s ON s.code = 'RTC101' AND s.tenant_id = t.id
JOIN class_sections cs ON cs.tenant_id = t.id AND cs.name LIKE 'RTC_SEC_%'
WHERE t.slug = 'rtc-load'
  AND NOT EXISTS (
    SELECT 1 FROM faculty_subject_assignments a
    WHERE a.faculty_id = u.id AND a.subject_id = s.id AND a.class_section_id = cs.id);

-- 5 students per section
INSERT INTO students (first_name, last_name, roll_number, class_section_id, active,
                      consent_given, consent_given_at, consent_version, tenant_id, created_at, updated_at)
SELECT 'RTC', 'Student ' || (g % 5 + 1),
       'RTC_S_' || cs.name || '_' || (g % 5 + 1),
       cs.id, true, true, now(), 'loadtest-v1', t.id, now(), now()
FROM tenants t
JOIN class_sections cs ON cs.tenant_id = t.id AND cs.name LIKE 'RTC_SEC_%'
CROSS JOIN generate_series(1, 5) g
WHERE t.slug = 'rtc-load'
  AND NOT EXISTS (
    SELECT 1 FROM students st WHERE st.roll_number = 'RTC_S_' || cs.name || '_' || (g % 5 + 1)
      AND st.tenant_id = t.id);

COMMIT;

-- Manifest for the load script is generated on the host:
--   docker exec classsight-postgres-1 psql -U classsight -d classsight -c \
--     "SELECT cs.name, a.id, r.id, c.id FROM tenants t JOIN class_sections cs ON cs.tenant_id=t.id AND cs.name LIKE 'RTC_SEC_%' JOIN faculty_subject_assignments a ON a.class_section_id=cs.id AND a.active JOIN rooms r ON r.tenant_id=t.id AND r.name='RTC Room 1' JOIN cameras c ON c.tenant_id=t.id AND c.name='RTC Camera 1' WHERE t.slug='rtc-load' ORDER BY cs.name" \
--     --csv > manifest.csv
