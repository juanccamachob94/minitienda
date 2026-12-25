package com.minitienda.orders.report;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private static final int MIN_DAYS = 1;
    private static final int MAX_DAYS = 90;

    private final ReportRepository reports;

    public ReportController(ReportRepository reports) {
        this.reports = reports;
    }

    @GetMapping("/daily-sales")
    public List<DailySales> dailySales(@RequestParam(defaultValue = "7") int days) {
        int bounded = Math.clamp(days, MIN_DAYS, MAX_DAYS);
        return reports.dailySales(bounded);
    }
}
