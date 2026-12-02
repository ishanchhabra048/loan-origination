package com.ishanchhabra.loan_origination;

import com.ishanchhabra.loan_origination.utility.CoreDataPushJob;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.security.SecureRandom;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = {
        "app.overdue-review.enabled=false",
        "app.core-data-push.enabled=false"
})
class LoanOriginationApplicationTests {

    @Autowired
    private ApplicationContext context;

    @DynamicPropertySource
    static void jwtConfiguration(DynamicPropertyRegistry registry) {
        byte[] secret = new byte[32];
        new SecureRandom().nextBytes(secret);
        String encodedSecret = Base64.getEncoder().encodeToString(secret);
        registry.add("JWT_SECRET", () -> encodedSecret);
    }

    @Test
    void contextLoads() {
        assertTrue(context.getBeansOfType(CoreDataPushJob.class).isEmpty());
    }

}
