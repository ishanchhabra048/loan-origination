
package com.ishanchhabra.loan_origination.controller;

import com.ishanchhabra.loan_origination.enums.LoanProduct;
import com.ishanchhabra.loan_origination.model.ProductConfig;
import com.ishanchhabra.loan_origination.service.ProductConfigService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.sql.SQLException;

@RestController
@RequestMapping("/api/products")
public class ProductConfigController {

    private final ProductConfigService productConfigService;

    public ProductConfigController(
            ProductConfigService productConfigService) {

        this.productConfigService = productConfigService;
    }

    // Get all loan products
    @GetMapping
    public ResponseEntity<?> getAllProducts()
            throws SQLException {

        return ResponseEntity.ok(
                productConfigService.getAllProducts()
        );
    }

    // Get specific loan product
    @GetMapping("/{product}")
    public ResponseEntity<?> getProduct(
            @PathVariable LoanProduct product)
            throws SQLException {

        ProductConfig config =
                productConfigService.getProduct(product);

        if (config == null) {
            return ResponseEntity.notFound().build();
        }

        return ResponseEntity.ok(config);
    }
}
