package com.ishanchhabra.loan_origination.service;

import com.ishanchhabra.loan_origination.dao.ProductConfigDAO;
import com.ishanchhabra.loan_origination.enums.LoanProduct;
import com.ishanchhabra.loan_origination.model.ProductConfig;

import org.springframework.stereotype.Service;

import java.sql.SQLException;
import java.util.List;

@Service
public class ProductConfigService {

    private final ProductConfigDAO productConfigDAO;

    public ProductConfigService(ProductConfigDAO productConfigDAO) {
        this.productConfigDAO = productConfigDAO;
    }

    // Get all loan products
    public List<ProductConfig> getAllProducts()
            throws SQLException {

        return productConfigDAO.findAll();
    }

    // Get a specific loan product
    public ProductConfig getProduct(LoanProduct product)
            throws SQLException {

        return productConfigDAO.findByProduct(product);
    }
}