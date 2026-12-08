package com.tbl.lubricator.web;

import com.tbl.lubricator.domain.AppUser;
import com.tbl.lubricator.domain.Priority;
import com.tbl.lubricator.domain.Role;
import com.tbl.lubricator.service.AccessService;
import jakarta.validation.constraints.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Request and response shapes. Every text has a length limit and every number a sane range. */
public final class Dto {
    private Dto() {}

    public record LoginIn(@NotBlank @Size(max = 40) String username, @NotBlank @Size(max = 72) String password) {}

    public record ChangePasswordIn(@NotBlank @Size(max = 72) String currentPassword, @NotBlank @Size(max = 72) String newPassword) {}

    public record UserView(Long id, String username, String fullName, Role role, boolean active, boolean mustChangePassword,
                           String employeeId, String designation, String phone, String scopeDivision, String scopeSection,
                           List<String> modules, boolean canWrite, Instant lastLoginAt) {
        public static UserView of(AppUser u, AccessService access) {
            return new UserView(u.id, u.username, u.fullName, u.role, u.active, u.mustChangePassword, u.employeeId, u.designation,
                    u.phone, u.scopeDivision, u.scopeSection, access.modules(u), u.role.canWrite, u.lastLoginAt);
        }
    }

    public record UserCreate(@NotBlank @Pattern(regexp = "^[A-Za-z0-9._-]{3,40}$", message = "must be 3 to 40 letters, digits, dot, dash or underscore") String username,
                             @NotBlank @Size(max = 72) String password, @NotBlank @Size(max = 100) String fullName, @NotNull Role role,
                             @Size(max = 30) String employeeId, @Size(max = 60) String designation, @Size(max = 30) String phone,
                             @Size(max = 80) String scopeDivision, @Size(max = 80) String scopeSection) {}

    public record UserUpdate(@Size(max = 100) String fullName, Boolean active, @Size(max = 72) String password,
                             @Size(max = 30) String employeeId, @Size(max = 60) String designation, @Size(max = 30) String phone,
                             @Size(max = 80) String scopeDivision, @Size(max = 80) String scopeSection, Role role) {}

    public record LoginOut(String token, UserView user) {}

    /** Asset register (Excel "Asset management" sheet, RDSO 2.0 A) plus the location captured at installation. */
    public record MachineIn(@NotBlank @Pattern(regexp = "^[A-Za-z0-9._-]{1,60}$", message = "may use letters, digits, dot, dash and underscore only") String machineCode,
                            @Size(max = 60) String serialNo, @Size(max = 40) String model, @Size(max = 120) String name,
                            @Size(max = 80) String zone, @Size(max = 80) String division, @Size(max = 80) String section,
                            @Size(max = 10) String lineType, @Size(max = 80) String stationFrom, @Size(max = 80) String stationTo,
                            @Size(max = 40) String kmChainage, @Size(max = 120) String sseJurisdiction, @Size(max = 120) String adenJurisdiction,
                            @Size(max = 40) String curveNo, @DecimalMin("0") @DecimalMax("90") Double curveDegree,
                            @DecimalMin("0") @DecimalMax("100000") Double curveLengthM, @Size(max = 40) String contractCategory,
                            @DecimalMin("-90") @DecimalMax("90") Double lat, @DecimalMin("-180") @DecimalMax("180") Double lng,
                            @DecimalMin("0") @DecimalMax("100000") Double accuracyM, @Size(max = 20) String commissioningStatus,
                            LocalDate manufacturingDate, LocalDate warrantyStart, LocalDate warrantyEnd,
                            @Size(max = 60) String plcSerial, @Size(max = 60) String pumpMotorSerial,
                            @Size(max = 120) String solarPanelDetails, @Size(max = 120) String batteryDetails,
                            @Size(max = 30) String simImei, @Size(max = 30) String firmwareVersion,
                            @Size(max = 60) String lubricantType, @Size(max = 60) String lubricantBatch,
                            @Size(max = 1000) String notes) {}

    public record ServiceIn(@NotBlank @Size(max = 12) String kind, @Size(max = 1000) String notes,
                            @DecimalMin("0") @DecimalMax("100") Double greaseRefillKg, @Size(max = 200) String partsReplaced) {}

    public record AssignIn(Long technicianId) {}

    public record DeviceKeyOut(String deviceKey) {}

    /** One message from a machine. Doors: true = open. Values far outside the normal range are accepted and shown as sensor faults. */
    public record ReadingIn(@NotBlank @Pattern(regexp = "^[A-Za-z0-9._-]{1,60}$") String machineCode, Instant ts,
                            @DecimalMin("-100") @DecimalMax("1000") Double batteryV,
                            @DecimalMin("-100") @DecimalMax("200") Double greasePct,
                            @DecimalMin("-100") @DecimalMax("1000") Double solarA,
                            @DecimalMin("-100") @DecimalMax("500") Double tempC,
                            Boolean door1, Boolean door2, Boolean door3, Boolean pumpOn,
                            @PositiveOrZero Long wheelCount, @PositiveOrZero Long pumpRuns,
                            @Min(-200) @Max(0) Integer signalDbm, Boolean charging) {}

    public record CofIn(@NotNull Long machineId, @NotBlank @Size(max = 20) String inspectionType, Instant inspectionAt,
                        @NotBlank @Size(max = 100) String inspectorName, @NotBlank @Size(max = 30) String inspectorEmpId,
                        @DecimalMin("-90") @DecimalMax("90") Double lat, @DecimalMin("-180") @DecimalMax("180") Double lng,
                        @DecimalMin("0") @DecimalMax("100000") Double accuracyM,
                        @DecimalMin("0") @DecimalMax("2") Double p1Left, @DecimalMin("0") @DecimalMax("2") Double p1Right,
                        @DecimalMin("0") @DecimalMax("2") Double p2Left, @DecimalMin("0") @DecimalMax("2") Double p2Right,
                        @DecimalMin("0") @DecimalMax("2") Double p3Left, @DecimalMin("0") @DecimalMax("2") Double p3Right,
                        @DecimalMin("-30") @DecimalMax("80") Double ambientTempC, @NotBlank @Size(max = 10) String weather,
                        @Size(max = 500) String remarks, @Size(max = 20) List<Long> fileIds) {}

    public record BreakdownIn(@NotNull Long machineId, @NotBlank @Size(max = 60) String category,
                              @NotBlank @Size(max = 500) String description, Priority priority, Instant startAt,
                              @Size(max = 10) List<Long> fileIds) {}

    public record ResolveIn(@Size(max = 500) String resolution) {}

    public record WorkOrderIn(@NotNull Long machineId, @NotBlank @Size(max = 40) String type, @NotBlank @Size(max = 500) String issue,
                              Priority priority, LocalDate dueDate, Long assignedToId) {}

    public record WorkOrderUpdate(@Size(max = 12) String status, @Size(max = 1000) String notes, Long assignedToId,
                                  @Size(max = 300) String partsUsed) {}

    public record SpareIn(@NotBlank @Size(max = 40) String partNo, @NotBlank @Size(max = 120) String name, @Size(max = 20) String unit,
                          @PositiveOrZero Integer qty, @PositiveOrZero Integer minQty, @Size(max = 60) String location) {}

    public record AdjustIn(@NotNull @Min(-100000) @Max(100000) Integer delta) {}

    public record RuleIn(boolean enabled, @NotNull Priority priority, @Size(max = 60) String channels) {}

    public record RecipientIn(@NotBlank @Size(max = 20) String channel, @NotBlank @Size(max = 100) String name,
                              @NotBlank @Size(max = 120) String contact) {}

    public record MasterIn(@NotBlank @Size(max = 20) String type, @NotBlank @Size(max = 100) String name, Long parentId) {}

    public record PermIn(@NotNull Role role, @NotBlank @Size(max = 30) String module, boolean allowed) {}

    public record ReportRunIn(@NotBlank @Size(max = 80) String name, @NotBlank @Size(max = 30) String type,
                              @Size(max = 12) String from, @Size(max = 12) String to,
                              @Size(max = 80) String zone, @Size(max = 80) String division, @Size(max = 80) String section) {}
}
