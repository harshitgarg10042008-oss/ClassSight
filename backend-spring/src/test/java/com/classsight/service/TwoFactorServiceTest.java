package com.classsight.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.classsight.entity.User;
import com.classsight.entity.UserTotp;
import com.classsight.repository.TenantRepository;
import com.classsight.repository.TotpRecoveryCodeRepository;
import com.classsight.repository.TwoFactorChallengeRepository;
import com.classsight.repository.UserRepository;
import com.classsight.repository.UserTotpRepository;
import com.classsight.service.crypto.EncryptionKeyService;
import com.classsight.service.crypto.EnvelopeCipher;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class TwoFactorServiceTest {
    @Test
    void matchesRfc6238SixDigitVectorAndBase32Secret() {
        byte[] secret = TwoFactorService.decodeBase32("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ");
        assertArrayEquals("12345678901234567890".getBytes(java.nio.charset.StandardCharsets.US_ASCII), secret);
        assertEquals("287082", TwoFactorService.codeAt(secret, 1));
    }

    @Test
    void enrollmentPersistsOnlyEnvelopeCiphertext() {
        UserTotpRepository totps = mock(UserTotpRepository.class);
        when(totps.lockByUserId(77L)).thenReturn(Optional.empty());
        org.mockito.Mockito.when(totps.save(org.mockito.ArgumentMatchers.any(UserTotp.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        TwoFactorService service = new TwoFactorService(totps, mock(TotpRecoveryCodeRepository.class),
                mock(TwoFactorChallengeRepository.class), mock(UserRepository.class), mock(TenantRepository.class),
                new EnvelopeCipher(new EncryptionKeyService(EncryptionKeyService.DEV_DEFAULT_VALUE)),
                new com.classsight.security.PasswordUpgradeService(10),
                mock(com.classsight.service.AuthEventService.class),
                Clock.fixed(Instant.parse("2026-12-11T00:00:00Z"), ZoneOffset.UTC));
        User user = new User();
        user.setId(77L);
        user.setTenantId(9L);
        user.setEmail("totp@example.test");

        TwoFactorService.Enrollment enrollment = service.startEnrollment(user);
        ArgumentCaptor<UserTotp> captor = ArgumentCaptor.forClass(UserTotp.class);
        org.mockito.Mockito.verify(totps).save(captor.capture());
        UserTotp persisted = captor.getValue();
        assertEquals(false, persisted.getEnabled());
        assertNotNull(persisted.getSecretCiphertext());
        assertEquals("dev", persisted.getSecretKeyId());
        assertEquals("otpauth://totp/", enrollment.otpauthUri().substring(0, 15));
        assertEquals(32, enrollment.secret().length());
    }
}
