package com.ishanchhabra.loan_origination;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "app.overdue-review.enabled=false")
class LoanOriginationApplicationTests {

	@Test
	void contextLoads() {
	}

}
