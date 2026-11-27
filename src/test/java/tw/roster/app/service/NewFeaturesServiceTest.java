package tw.roster.app.service;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import tw.roster.app.domain.EmployeeInvite;
import tw.roster.app.domain.PublishedSchedule;
import tw.roster.app.domain.SubmissionLock;
import tw.roster.app.dto.RosterScheduleDtos;
import tw.roster.app.repository.AppUserRepository;
import tw.roster.app.repository.EmployeeInviteRepository;
import tw.roster.app.repository.PublishedScheduleRepository;
import tw.roster.app.repository.SubmissionLockRepository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class NewFeaturesServiceTest {

    @Test
    void inviteRegistrationBindsEmployeeNameAndMarksInviteUsed() {
        var userRepo = mock(AppUserRepository.class);
        var inviteRepo = mock(EmployeeInviteRepository.class);
        var service = new UserAccountService(userRepo, inviteRepo, new BCryptPasswordEncoder());

        var invite = new EmployeeInvite("ABCD-2345", "林小美", "manager",
                LocalDateTime.now().minusHours(1), LocalDateTime.now().plusDays(5));
        when(inviteRepo.findByInviteCode("ABCD-2345")).thenReturn(Optional.of(invite));
        when(userRepo.existsByUsernameIgnoreCase("amy.lin")).thenReturn(false);
        when(userRepo.existsByDisplayName("林小美")).thenReturn(false);
        when(userRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(inviteRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var user = service.registerWithInvite("abcd-2345", "amy.lin", "secret123");
        assertEquals("林小美", user.getDisplayName());
        assertEquals("EMPLOYEE", user.getRole());
        assertNotNull(invite.getUsedAt());
        assertThrows(IllegalArgumentException.class,
                () -> service.registerWithInvite("ABCD-2345", "amy2", "secret123"));
    }

    @Test
    void submissionLockBlocksDatesPastDeadline() {
        var lockRepo = mock(SubmissionLockRepository.class);
        var lockService = new SubmissionLockService(lockRepo);
        var from = LocalDate.of(2026, 12, 1);
        var to = LocalDate.of(2026, 12, 15);
        when(lockRepo.findAllByOrderByPeriodFromDescIdDesc()).thenReturn(List.of(
                new SubmissionLock(from, to, LocalDateTime.now().minusMinutes(5), "已截止", "manager", LocalDateTime.now())));

        assertThrows(IllegalArgumentException.class,
                () -> lockService.assertDatesUnlocked(List.of(LocalDate.of(2026, 12, 3))));
        assertDoesNotThrow(
                () -> lockService.assertDatesUnlocked(List.of(LocalDate.of(2026, 12, 20))));
    }

    @Test
    void publishedScheduleReturnsOnlyEmployeeOwnShifts() {
        var repo = mock(PublishedScheduleRepository.class);
        var service = new PublishedScheduleService(repo);
        var from = LocalDate.of(2026, 12, 1);
        var to = LocalDate.of(2026, 12, 15);

        when(repo.findByPeriodFromAndPeriodTo(from, to)).thenReturn(Optional.empty());
        when(repo.save(any(PublishedSchedule.class))).thenAnswer(inv -> inv.getArgument(0));

        var saved = service.save(from, to, "PUBLISHED", List.of(
                new RosterScheduleDtos.Entry(from, "早班", "外場", "11:00", "15:00", "林小美", false, true, true),
                new RosterScheduleDtos.Entry(from, "晚班", "內場", "17:00", "21:00", "王小明", false, true, true)
        ), "manager");
        assertEquals("PUBLISHED", saved.status());
        assertEquals(2, saved.assignedRequiredSlots());
    }

    @Test
    void managerCanRenameEmployeeAndAllowSameDisplayName() {
        var userRepo = mock(AppUserRepository.class);
        var inviteRepo = mock(EmployeeInviteRepository.class);
        var service = new UserAccountService(userRepo, inviteRepo, new BCryptPasswordEncoder());

        var user = new tw.roster.app.domain.AppUser("amy.lin", "舊名字", "hash", "EMPLOYEE", LocalDateTime.now());
        when(userRepo.findById(1L)).thenReturn(Optional.of(user));
        when(userRepo.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

        var renamed = service.renameUser(1L, "新名字");
        assertEquals("新名字", renamed.displayName());
        var sameName = service.renameUser(1L, "重複名");
        assertEquals("重複名", sameName.displayName());
        assertThrows(IllegalArgumentException.class, () -> service.renameUser(1L, "   "));
    }

    @Test
    void dailyCheckSheetExportsPortraitA4WithTwoDaysPerPage() throws Exception {
        var exporter = new tw.roster.app.export.DailyCheckSheetExcelExporter();
        var d1 = LocalDate.of(2026, 11, 25);
        var d4 = d1.plusDays(3);
        var schedule = new RosterScheduleDtos.ScheduleResponse(4, 4, 0, List.of(
                new RosterScheduleDtos.Entry(d1, "早班", "內場", "11:00", "15:00", "周經理", false, true, true),
                new RosterScheduleDtos.Entry(d1, "晚班", "內場", "17:00", "21:00", "周經理", false, true, true),
                new RosterScheduleDtos.Entry(d1, "早班", "外場", "11:00", "15:00", "林偉翔", false, true, true),
                new RosterScheduleDtos.Entry(d1, "晚班", "外場", "18:00", "00:00", "闞胤", false, true, true, "中和")
        ), List.of());

        byte[] bytes = exporter.create(schedule, d1, d4);
        try (var wb = new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(bytes))) {
            var sheet = wb.getSheet("每日管理檢查總表");
            assertNotNull(sheet);
            assertFalse(sheet.getPrintSetup().getLandscape());
            assertEquals(org.apache.poi.ss.usermodel.PrintSetup.A4_PAPERSIZE, sheet.getPrintSetup().getPaperSize());
            assertEquals(1, sheet.getRowBreaks().length, "4 days at 2 days per page should have 1 page break");
            assertEquals("每日管理檢查總表", sheet.getRow(0).getCell(0).getStringCellValue());
            assertEquals("周經理", sheet.getRow(2).getCell(1).getStringCellValue());
            assertEquals("11-15", sheet.getRow(2).getCell(2).getStringCellValue());
            assertEquals("17-21", sheet.getRow(2).getCell(7).getStringCellValue());
            assertEquals("中和", sheet.getRow(9).getCell(7).getStringCellValue());
        }
    }

    @Test
    void loginAttemptServiceLocksAfterFiveFailuresAndClearsOnSuccess() {
        var attempts = new LoginAttemptService();
        String key = "amy|127.0.0.1";
        for (int i = 0; i < 5; i++) {
            attempts.recordFailure(key);
        }
        assertThrows(IllegalArgumentException.class, () -> attempts.checkAllowed(key));
        attempts.recordSuccess(key);
        assertDoesNotThrow(() -> attempts.checkAllowed(key));
    }

    @Test
    void passwordChangeAndManagerResetWork() {
        var userRepo = mock(AppUserRepository.class);
        var inviteRepo = mock(EmployeeInviteRepository.class);
        var encoder = new BCryptPasswordEncoder();
        var service = new UserAccountService(userRepo, inviteRepo, encoder);

        var user = new tw.roster.app.domain.AppUser("amy", "林小美", encoder.encode("oldpass"), "EMPLOYEE", LocalDateTime.now());
        when(userRepo.findByUsernameIgnoreCase("amy")).thenReturn(Optional.of(user));
        when(userRepo.findById(1L)).thenReturn(Optional.of(user));
        when(userRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        assertThrows(IllegalArgumentException.class, () -> service.changeOwnPassword("amy", "wrong", "newpass1"));
        service.changeOwnPassword("amy", "oldpass", "newpass1");
        assertTrue(encoder.matches("newpass1", user.getPasswordHash()));

        var reset = service.resetUserPassword(1L, "manager");
        assertEquals(8, reset.temporaryPassword().length());
        assertTrue(encoder.matches(reset.temporaryPassword(), user.getPasswordHash()));
    }

    @Test
    void branchManagerCannotManageOtherBranchOrManagerAccounts() {
        var userRepo = mock(AppUserRepository.class);
        var inviteRepo = mock(EmployeeInviteRepository.class);
        var encoder = new BCryptPasswordEncoder();
        var service = new UserAccountService(userRepo, inviteRepo, encoder);

        var otherBranchEmp = new tw.roster.app.domain.AppUser("bob", "王小明", encoder.encode("pass1234"), "EMPLOYEE", 2L, LocalDateTime.now());
        var sameBranchMgr = new tw.roster.app.domain.AppUser("mgr1", "分店長", encoder.encode("pass1234"), "MANAGER", 1L, LocalDateTime.now());
        when(userRepo.findById(10L)).thenReturn(Optional.of(otherBranchEmp));
        when(userRepo.findById(11L)).thenReturn(Optional.of(sameBranchMgr));

        // Branch 1 manager cannot delete/rename/reset branch 2 employee
        assertThrows(IllegalArgumentException.class, () -> service.deleteUser(10L, "mgr1", 1L, false));
        assertThrows(IllegalArgumentException.class, () -> service.renameUser(10L, "新名", 1L, false));
        assertThrows(IllegalArgumentException.class, () -> service.resetUserPassword(10L, "mgr1", 1L, false));

        // Branch 1 manager cannot delete another MANAGER, but ADMIN can
        assertThrows(IllegalArgumentException.class, () -> service.deleteUser(11L, "mgr2", 1L, false));
        assertDoesNotThrow(() -> service.deleteUser(11L, "admin", 1L, true));
    }

    @Test
    void bootstrapMigratesLegacyManagerToAdminAndDirectCreateWorks() {
        var userRepo = mock(AppUserRepository.class);
        var inviteRepo = mock(EmployeeInviteRepository.class);
        var encoder = new BCryptPasswordEncoder();
        var service = new UserAccountService(userRepo, inviteRepo, encoder);

        var legacy = new tw.roster.app.domain.AppUser("manager", "經理", encoder.encode("root"), "ADMIN", null, LocalDateTime.now());
        when(userRepo.findByUsernameIgnoreCase("admin")).thenReturn(Optional.empty());
        when(userRepo.findByUsernameIgnoreCase("manager")).thenReturn(Optional.of(legacy));
        when(userRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.ensureBootstrapManager("admin", "admin");
        assertEquals("admin", legacy.getUsername());
        assertTrue(encoder.matches("admin", legacy.getPasswordHash()));

        when(userRepo.existsByUsernameIgnoreCase("store2_mgr")).thenReturn(false);
        when(userRepo.existsByDisplayName("二店店長")).thenReturn(false);
        var created = service.createUserDirect("store2_mgr", "二店店長", "pass1234", "MANAGER", 2L);
        assertEquals("store2_mgr", created.username());
        assertEquals("MANAGER", created.role());
        assertEquals(2L, created.branchId());
    }

    @Test
    void crossBranchConflictAndUserTransferAndDeactivateWork() {
        var repo = mock(PublishedScheduleRepository.class);
        var auditRepo = mock(tw.roster.app.repository.ScheduleAuditLogRepository.class);
        var branchService = mock(BranchService.class);
        when(branchService.findNameById(1L)).thenReturn("總店");
        var schedService = new PublishedScheduleService(repo, auditRepo, branchService);

        var date = LocalDate.of(2026, 12, 1);
        var existingSched = new PublishedSchedule(1L, date, date.plusDays(14), "PUBLISHED", "admin", LocalDateTime.now());
        existingSched.replaceEntries(List.of(new tw.roster.app.domain.PublishedScheduleEntry(
                date, "早班", "外場", java.time.LocalTime.of(11, 0), java.time.LocalTime.of(15, 0),
                "林小美", null, false, true, true)));
        when(repo.findAllByPeriodToGreaterThanEqualAndPeriodFromLessThanEqualOrderByPeriodFromAsc(any(), any()))
                .thenReturn(List.of(existingSched));

        // Branch 2 trying to assign 林小美 on the same date & overlapping time must fail
        assertThrows(IllegalArgumentException.class, () -> schedService.save(2L, date, date.plusDays(14), "PUBLISHED",
                List.of(new RosterScheduleDtos.Entry(date, "早班", "外場", "11:00", "15:00", "林小美", false, true, true)),
                "admin"));

        // User transfer & deactivate
        var userRepo = mock(AppUserRepository.class);
        var inviteRepo = mock(EmployeeInviteRepository.class);
        var userService = new UserAccountService(userRepo, inviteRepo, new BCryptPasswordEncoder());
        var emp = new tw.roster.app.domain.AppUser("amy", "林小美", "hash", "EMPLOYEE", 1L, LocalDateTime.now());
        when(userRepo.findById(5L)).thenReturn(Optional.of(emp));
        when(userRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var transferred = userService.transferUserBranch(5L, 3L);
        assertEquals(3L, transferred.branchId());
        var deactivated = userService.setUserActive(5L, false, "admin", null, true);
        assertFalse(deactivated.active());
    }

    @Test
    void branchManagerCannotDeleteOtherBranchInviteOrLock() {
        var userRepo = mock(AppUserRepository.class);
        var inviteRepo = mock(EmployeeInviteRepository.class);
        var userService = new UserAccountService(userRepo, inviteRepo, new BCryptPasswordEncoder());
        var otherInvite = new EmployeeInvite("CODE-1234", "乙店人員", 2L, "EMPLOYEE", "admin",
                LocalDateTime.now(), LocalDateTime.now().plusDays(7));
        when(inviteRepo.findById(9L)).thenReturn(Optional.of(otherInvite));

        assertThrows(IllegalArgumentException.class, () -> userService.revokeInvite(9L, 1L, false));
        assertThrows(IllegalArgumentException.class, () -> userService.deleteInvite(9L, 1L, false));
        assertDoesNotThrow(() -> userService.deleteInvite(9L, 1L, true));

        var lockRepo = mock(SubmissionLockRepository.class);
        var lockService = new SubmissionLockService(lockRepo);
        var otherLock = new SubmissionLock(2L, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 15),
                LocalDateTime.now().plusDays(1), "乙店截止", "admin", LocalDateTime.now());
        when(lockRepo.findById(8L)).thenReturn(Optional.of(otherLock));

        assertThrows(IllegalArgumentException.class, () -> lockService.delete(8L, 1L, false));
        assertDoesNotThrow(() -> lockService.delete(8L, 1L, true));
    }

    @Test
    void taiwanHolidayImportAndAttendanceReconciliationExcelWork() throws Exception {
        var specialSvc = mock(SpecialDateService.class);
        var importer = new TaiwanHolidayImportService(specialSvc, new com.fasterxml.jackson.databind.ObjectMapper());
        String sampleJson = """
                [
                  {"date":"20260101","week":"四","isHoliday":true,"description":"開國紀念日"},
                  {"date":"20260103","week":"六","isHoliday":true,"description":""},
                  {"date":"20260207","week":"六","isHoliday":false,"description":"補行上班"}
                ]
                """;
        var imported = importer.importFromJson(2026, sampleJson);
        assertEquals(1, imported.holidays());
        assertEquals(1, imported.makeupWorkdays());
        verify(specialSvc).upsert(null, true, LocalDate.of(2026, 1, 1), "HOLIDAY", "開國紀念日", true);
        verify(specialSvc).upsert(null, true, LocalDate.of(2026, 2, 7), "WEEKDAY", "補行上班", true);

        var attRepo = mock(tw.roster.app.repository.AttendanceRecordRepository.class);
        var pubSvc = mock(PublishedScheduleService.class);
        var attSvc = new AttendanceService(attRepo, pubSvc, null);
        var d1 = LocalDate.of(2026, 12, 1);
        var rec = new tw.roster.app.domain.AttendanceRecord(1L, "amy", "林小美", d1,
                d1.atTime(11, 0), "準時", d1.atTime(11, 0));
        rec.clockOut(d1.atTime(15, 30), null);
        when(attRepo.findAllByBranchIdAndWorkDateBetweenOrderByWorkDateAscClockInAsc(1L, d1, d1))
                .thenReturn(List.of(rec));
        when(pubSvc.findForPeriod(1L, d1, d1)).thenReturn(Optional.of(
                new PublishedScheduleService.PublishedScheduleView(1L, d1.toString(), d1.toString(),
                        "PUBLISHED", "admin", d1.atTime(10, 0).toString(), 1, 1, 0,
                        List.of(new RosterScheduleDtos.Entry(d1, "早班", "外場", "11:00", "15:00",
                                "林小美", false, true, true)))));

        var report = attSvc.buildReconciliation(1L, d1, d1);
        assertEquals(1, report.summaries().size());
        assertEquals(240, report.summaries().getFirst().scheduledMinutes());
        assertEquals(270, report.summaries().getFirst().actualMinutes());
        assertEquals(30, report.summaries().getFirst().diffMinutes());

        byte[] xlsx = new tw.roster.app.export.PayrollReconciliationExcelExporter().create("總店", report);
        try (var wb = new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(xlsx))) {
            assertNotNull(wb.getSheet("員工工時彙總對帳"));
            assertNotNull(wb.getSheet("每日打卡與排班明細"));
            assertEquals(4.5, wb.getSheet("員工工時彙總對帳").getRow(1).getCell(5).getNumericCellValue(), 0.01);
        }
    }

    @Test
    void sharedInviteAllowsSameDisplayNameAndEnforcesMaxUsesAndUniqueUsername() {
        var userRepo = mock(AppUserRepository.class);
        var inviteRepo = mock(EmployeeInviteRepository.class);
        var userService = new UserAccountService(userRepo, inviteRepo, new BCryptPasswordEncoder());
        var sharedInvite = new EmployeeInvite("OPEN-2026", "信義店開站共用碼", 1L, "EMPLOYEE", "admin",
                LocalDateTime.now(), LocalDateTime.now().plusDays(7), 2);
        when(inviteRepo.findByInviteCode("OPEN-2026")).thenReturn(Optional.of(sharedInvite));
        when(inviteRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(userRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(userRepo.existsByUsernameIgnoreCase("chen1")).thenReturn(false);
        when(userRepo.existsByUsernameIgnoreCase("chen2")).thenReturn(false);

        var preview = userService.previewInvite("OPEN-2026");
        assertTrue(preview.shared());
        assertEquals(2, preview.remainingUses());

        var u1 = userService.registerWithInvite("OPEN-2026", "chen1", "secret123", "陳小明");
        var u2 = userService.registerWithInvite("OPEN-2026", "chen2", "secret123", "陳小明");
        assertEquals("陳小明", u1.getDisplayName());
        assertEquals("陳小明", u2.getDisplayName());
        assertEquals(2, sharedInvite.getUsedCount());

        assertThrows(IllegalArgumentException.class,
                () -> userService.registerWithInvite("OPEN-2026", "chen3", "secret123", "陳小明"));
    }

    @Test
    void rosterNameAndRoleAdjustmentWorkAsExpected() {
        var userRepo = mock(AppUserRepository.class);
        var inviteRepo = mock(EmployeeInviteRepository.class);
        var userService = new UserAccountService(userRepo, inviteRepo, new BCryptPasswordEncoder());

        var mgr = new tw.roster.app.domain.AppUser("wang", "王小明", "hash", "MANAGER", 1L, LocalDateTime.now());
        mgr.updateRosterName("王經理");
        var hq = new tw.roster.app.domain.AppUser("chen", "陳大明", "hash", "ADMIN", null, LocalDateTime.now());
        hq.updateRosterName("陳主管");
        var emp = new tw.roster.app.domain.AppUser("lin", "林小美", "hash", "EMPLOYEE", 1L, LocalDateTime.now());

        assertEquals("王經理", mgr.getEffectiveRosterName());
        assertEquals("陳主管", hq.getEffectiveRosterName());
        assertEquals("林小美", emp.getEffectiveRosterName());

        when(userRepo.findAllByOrderByRoleDescDisplayNameAsc()).thenReturn(List.of(hq, mgr, emp));
        var assignable = userService.listAssignableRosterNamesByBranch(1L);
        assertTrue(assignable.contains("王經理"));
        assertTrue(assignable.contains("陳主管"));
        assertTrue(assignable.contains("林小美"));

        when(userRepo.findById(3L)).thenReturn(Optional.of(emp));
        when(userRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        var promoted = userService.updateUserRole(3L, "MANAGER", 1L, "admin");
        assertEquals("MANAGER", promoted.role());

        assertThrows(IllegalArgumentException.class,
                () -> userService.updateUserRole(3L, "EMPLOYEE", 1L, "lin"));
    }
}
