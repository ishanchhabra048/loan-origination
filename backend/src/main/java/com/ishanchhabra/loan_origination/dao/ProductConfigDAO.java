
package com.ishanchhabra.loan_origination.dao;

import com.ishanchhabra.loan_origination.enums.LoanProduct;
import com.ishanchhabra.loan_origination.model.ProductConfig;
import com.ishanchhabra.loan_origination.utility.DbConnectionFactory;

import org.springframework.stereotype.Repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

@Repository
public class ProductConfigDAO {

    private final DbConnectionFactory connectionFactory;

    public ProductConfigDAO(DbConnectionFactory connectionFactory) {
        this.connectionFactory = connectionFactory;
    }

    // 1. Find configuration by loan product
    public ProductConfig findByProduct(LoanProduct product) throws SQLException {

        try (Connection connection = connectionFactory.getConnection()) {
            return findByProduct(connection, product, false);
        }
    }

    public ProductConfig findByProductForShare(
            Connection connection, LoanProduct product) throws SQLException {

        return findByProduct(connection, product, true);
    }

    private ProductConfig findByProduct(
            Connection connection, LoanProduct product, boolean lock) throws SQLException {

        String sql = """
                SELECT * FROM product_config
                WHERE product_code = ?
                """;
        if (lock) {
            sql += "FOR SHARE";
        }

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, product.name());

            try (ResultSet rs = statement.executeQuery()) {
                if (rs.next()) {
                    return mapRow(rs);
                }
            }
        }
        return null;
    }

    // 2. Retrieve all loan products
    public List<ProductConfig> findAll() throws SQLException {

        String sql = "SELECT * FROM product_config";

        List<ProductConfig> products = new ArrayList<>();

        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rs = statement.executeQuery()) {

            while (rs.next()) {
                products.add(mapRow(rs));
            }
        }

        return products;
    }

    // 3. Convert database row into ProductConfig object
    private ProductConfig mapRow(ResultSet rs)
            throws SQLException {

        ProductConfig config = new ProductConfig();

        config.setProductCode(
                LoanProduct.valueOf(rs.getString("product_code"))
        );

        config.setMinAmount(rs.getBigDecimal("min_amount"));
        config.setMaxAmount(rs.getBigDecimal("max_amount"));

        config.setMinTenure(rs.getInt("min_tenure"));
        config.setMaxTenure(rs.getInt("max_tenure"));

        config.setMinIncome(rs.getBigDecimal("min_income"));
        config.setAnnualRate(rs.getBigDecimal("annual_rate"));

        config.setCoBorrowerAllowed(
                rs.getBoolean("co_borrower_allowed")
        );

        return config;
    }
}
