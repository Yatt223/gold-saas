package com.goldsaas.gold_saas.report;

import com.goldsaas.gold_saas.report.ReportDtos.*;
import com.goldsaas.gold_saas.security.AuthUser;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/reports")
@RequiredArgsConstructor
public class ReportController {
    private final ReportService service;

    @GetMapping("/activity")
    @PreAuthorize("hasAuthority('REPORT_VIEW')")
    public ActivityReport activity(@AuthenticationPrincipal AuthUser me,
                                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.activity(me, from, to);
    }

    @GetMapping("/pending")
    @PreAuthorize("hasAuthority('REPORT_VIEW')")
    public List<PendingItem> pending(@AuthenticationPrincipal AuthUser me) {
        return service.pending(me);
    }

    @GetMapping("/daily")
    @PreAuthorize("hasAuthority('REPORT_VIEW')")
    public DailyReport daily(@AuthenticationPrincipal AuthUser me, @RequestParam UUID branchId,
                             @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return service.daily(me, branchId, date);
    }

    @GetMapping("/consolidated")
    @PreAuthorize("hasAuthority('REPORT_COMPANY')")
    public ConsolidatedReport consolidated(@AuthenticationPrincipal AuthUser me) {
        return service.consolidated(me);
    }

    @GetMapping("/position")
    @PreAuthorize("hasAuthority('REPORT_COMPANY')")
    public List<PositionRow> position(@AuthenticationPrincipal AuthUser me) {
        return service.position(me);
    }

    @GetMapping("/activity/export")
    @PreAuthorize("hasAuthority('REPORT_EXPORT')")
    public ResponseEntity<byte[]> exportActivity(@AuthenticationPrincipal AuthUser me,
                                                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return csv(service.exportActivity(me, from, to));
    }

    @GetMapping("/daily/export")
    @PreAuthorize("hasAuthority('REPORT_EXPORT')")
    public ResponseEntity<byte[]> exportDaily(@AuthenticationPrincipal AuthUser me, @RequestParam UUID branchId,
                                              @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return csv(service.exportDaily(me, branchId, date));
    }

    @GetMapping("/position/export")
    @PreAuthorize("hasAuthority('REPORT_EXPORT') and hasAuthority('REPORT_COMPANY')")
    public ResponseEntity<byte[]> exportPosition(@AuthenticationPrincipal AuthUser me) {
        return csv(service.exportPosition(me));
    }

    private ResponseEntity<byte[]> csv(CsvFile f) {
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(f.filename()).build().toString())
                .body(f.content());
    }
}