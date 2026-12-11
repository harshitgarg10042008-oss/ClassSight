package com.classsight.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PasswordPolicyTest {

    @Test
    void acceptsStrongPassword() {
        assertNull(PasswordPolicy.violation("Tr0ub4dor&3xample!", "admin@school.edu", "admin"));
        assertTrue(PasswordPolicy.isValid("correct horse battery", "a@b.co", "user1"));
    }

    @Test
    void rejectsShortAndNull() {
        assertEquals("TOO_SHORT", PasswordPolicy.violation("short1", "a@b.co", "user"));
        assertEquals("TOO_SHORT", PasswordPolicy.violation("123456789", "a@b.co", "user"));
        assertEquals("REQUIRED", PasswordPolicy.violation(null, "a@b.co", "user"));
    }

    @Test
    void rejectsCommonPasswordsCaseInsensitively() {
        assertEquals("COMMON_PASSWORD", PasswordPolicy.violation("Password123", "a@b.co", "user"));
        assertEquals("COMMON_PASSWORD", PasswordPolicy.violation("ClassSight123", "a@b.co", "user"));
    }

    @Test
    void rejectsEmailAndUsernameMatches() {
        assertEquals("MATCHES_EMAIL", PasswordPolicy.violation("schooladmin@x.edu", "schooladmin@x.edu", "someone"));
        assertEquals("MATCHES_EMAIL", PasswordPolicy.violation("schooladmin", "schooladmin@x.edu", "someone"));
        assertEquals("MATCHES_USERNAME", PasswordPolicy.violation("teacheruser", "t@school.edu", "TeacherUser"));
    }
}
