
package com.ishanchhabra.loan_origination.service;

import com.ishanchhabra.loan_origination.dao.CustomerDAO;
import com.ishanchhabra.loan_origination.model.Customer;
import com.ishanchhabra.loan_origination.utility.BusinessClock;
import com.ishanchhabra.loan_origination.exception.DuplicateCustomerException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;

import java.time.LocalDate;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CustomerServiceTest {

    private CustomerDAO customerDAO;
    private CustomerService customerService;
    private Customer customer;

    @BeforeEach
    void setup() {

        customerDAO = mock(CustomerDAO.class);

        BusinessClock businessClock =
                new BusinessClock("2026-11-29");

        customerService =
                new CustomerService(customerDAO, businessClock);

        customer = new Customer();

        customer.setName("Rahul Sharma");
        customer.setMobile("9876543210");
        customer.setDateOfBirth(LocalDate.of(2002, 5, 15));
        customer.setAddress("Delhi");
        customer.setKycDetails("Verified");
    }

    // Test 1: Successful customer registration
    @Test
    void shouldRegisterCustomer() throws SQLException {

        when(customerDAO.findByMobile("9876543210"))
                .thenReturn(null);

        when(customerDAO.save(customer))
                .thenReturn(1L);

        long customerId =
                customerService.registerCustomer(customer);

        assertEquals(1L, customerId);

        verify(customerDAO).save(customer);
    }

    // Test 2: Invalid customer name
    @Test
    void shouldRejectEmptyName() {

        customer.setName("");

        assertThrows(
                IllegalArgumentException.class,
                () -> customerService.registerCustomer(customer)
        );
    }

    // Test 3: Invalid mobile number
    @Test
    void shouldRejectInvalidMobile() {

        customer.setMobile("12345");

        assertThrows(
                IllegalArgumentException.class,
                () -> customerService.registerCustomer(customer)
        );
    }

    // Test 4: Future date of birth
    @Test
    void shouldRejectFutureDateOfBirth() {

        customer.setDateOfBirth(LocalDate.of(2027, 1, 1));

        assertThrows(
                IllegalArgumentException.class,
                () -> customerService.registerCustomer(customer)
        );
    }

    // Test 5: Duplicate mobile number
    @Test
    void shouldRejectDuplicateMobile() throws SQLException {

        when(customerDAO.findByMobile("9876543210"))
                .thenReturn(customer);

        assertThrows(
                DuplicateCustomerException.class,
                () -> customerService.registerCustomer(customer)
        );

        verify(customerDAO, never()).save(any(Customer.class));
    }
}
