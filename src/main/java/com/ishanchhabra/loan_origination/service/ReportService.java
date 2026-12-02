package com.ishanchhabra.loan_origination.service;

import com.ishanchhabra.loan_origination.dao.ReportDAO;
import com.ishanchhabra.loan_origination.dao.ReportDAO.ApplicationRegisterRow;
import com.ishanchhabra.loan_origination.dao.ReportDAO.CustomerRow;
import com.ishanchhabra.loan_origination.dao.ReportDAO.DisbursementPeriod;
import com.ishanchhabra.loan_origination.dao.ReportDAO.DisbursementRow;
import com.ishanchhabra.loan_origination.dao.ReportDAO.OverdueReviewRow;
import com.ishanchhabra.loan_origination.dao.ReportDAO.RepeatApplicantRow;
import com.ishanchhabra.loan_origination.enums.LoanProduct;
import com.ishanchhabra.loan_origination.enums.LoanStatus;
import com.ishanchhabra.loan_origination.utility.BusinessClock;
import org.springframework.stereotype.Service;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

@Service
public class ReportService {

    private final ReportDAO reportDAO;
    private final BusinessClock businessClock;

    public ReportService(ReportDAO reportDAO, BusinessClock businessClock) {
        this.reportDAO = reportDAO;
        this.businessClock = businessClock;
    }

    public List<ApplicationRegisterRow> getApplicationRegister(LoanProduct product, LoanStatus status)
            throws SQLException {
        return reportDAO.findApplicationRegister(product, status);
    }

    public List<?> getPipeline(String groupBy) throws SQLException {
        if ("product-status".equals(groupBy)) {
            return reportDAO.findProductPipeline();
        }
        if ("branch-product".equals(groupBy)) {
            return reportDAO.findBranchPipeline();
        }
        throw new IllegalArgumentException("groupBy must be product-status or branch-product");
    }

    public List<DisbursementRow> getDisbursements(
            LocalDate startDate, LocalDate endDate, String groupBy, boolean branchWise) throws SQLException {
        if (startDate.isAfter(endDate)) {
            throw new IllegalArgumentException("startDate must be on or before endDate");
        }
        if (startDate.getYear() < 1000 || endDate.getYear() > 9999) {
            throw new IllegalArgumentException("Dates must be within MySQL's supported years 1000 to 9999");
        }

        DisbursementPeriod period = switch (groupBy) {
            case "daily" -> DisbursementPeriod.DAILY;
            case "monthly" -> DisbursementPeriod.MONTHLY;
            case "quarterly" -> DisbursementPeriod.QUARTERLY;
            default -> throw new IllegalArgumentException("groupBy must be daily, monthly or quarterly");
        };
        return reportDAO.findDisbursements(startDate, endDate, period, branchWise);
    }

    public List<OverdueReviewRow> getOverdueReviews() throws SQLException {
        return reportDAO.findOverdueReviews(businessClock.today());
    }

    public List<CustomerRow> getCustomersWithoutDisbursement() throws SQLException {
        return reportDAO.findCustomersWithoutDisbursement();
    }

    public List<RepeatApplicantRow> getRepeatApplicants() throws SQLException {
        return reportDAO.findRepeatApplicants();
    }
}
