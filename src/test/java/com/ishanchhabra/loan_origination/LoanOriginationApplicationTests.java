package com.ishanchhabra.loan_origination;

import com.ishanchhabra.loan_origination.utility.CoreDataPushJob;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = {
        "app.overdue-review.enabled=false",
        "app.core-data-push.enabled=false"
})
class LoanOriginationApplicationTests {

    @Autowired
    private ApplicationContext context;

    @Test
    void contextLoads() {
        assertTrue(context.getBeansOfType(CoreDataPushJob.class).isEmpty());
    }

}
