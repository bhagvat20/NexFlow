package com.nexflow.config;

import com.nexflow.domain.entity.*;
import com.nexflow.domain.enums.*;
import com.nexflow.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Component
@Profile("!test")
public class DataInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    private final OrganizationRepository orgRepo;
    private final RoleRepository roleRepo;
    private final UserRepository userRepo;
    private final RetryPolicyRepository retryPolicyRepo;
    private final WorkflowRepository workflowRepo;
    private final WorkflowVersionRepository versionRepo;
    private final WorkflowExecutionRepository executionRepo;
    private final TaskExecutionRepository taskExecRepo;
    private final RetryAttemptRepository retryAttemptRepo;
    private final TaskLogRepository taskLogRepo;
    private final AuditLogRepository auditLogRepo;
    private final NotificationRepository notificationRepo;
    private final PasswordEncoder passwordEncoder;

    public DataInitializer(OrganizationRepository orgRepo, RoleRepository roleRepo, UserRepository userRepo,
                           RetryPolicyRepository retryPolicyRepo, WorkflowRepository workflowRepo,
                           WorkflowVersionRepository versionRepo, WorkflowExecutionRepository executionRepo,
                           TaskExecutionRepository taskExecRepo, RetryAttemptRepository retryAttemptRepo,
                           TaskLogRepository taskLogRepo, AuditLogRepository auditLogRepo,
                           NotificationRepository notificationRepo, PasswordEncoder passwordEncoder) {
        this.orgRepo = orgRepo;
        this.roleRepo = roleRepo;
        this.userRepo = userRepo;
        this.retryPolicyRepo = retryPolicyRepo;
        this.workflowRepo = workflowRepo;
        this.versionRepo = versionRepo;
        this.executionRepo = executionRepo;
        this.taskExecRepo = taskExecRepo;
        this.retryAttemptRepo = retryAttemptRepo;
        this.taskLogRepo = taskLogRepo;
        this.auditLogRepo = auditLogRepo;
        this.notificationRepo = notificationRepo;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (roleRepo.count() > 0 && userRepo.count() > 0) {
            log.info("Database already initialized; skipping seed.");
            return;
        }
        log.info("Seeding NexFlow enterprise demo data...");

        // 1. Roles
        Role superAdminRole = ensureRole(RoleName.SUPER_ADMIN, "Platform-wide super administrator across all organizations");
        Role adminRole = ensureRole(RoleName.ADMIN, "Organization administrator managing workflows, users, and policies");
        Role managerRole = ensureRole(RoleName.WORKFLOW_MANAGER, "Monitors executions, retries failed tasks, views analytics");
        Role operatorRole = ensureRole(RoleName.OPERATOR, "Executes assigned manual workflow tasks and updates status");

        // 2. Organizations
        Organization bharat = new Organization();
        bharat.setName("Bharat Commerce Pvt. Ltd.");
        bharat.setSlug("bharat-commerce");
        bharat.setDescription("Primary Indian e-commerce and order fulfillment tenant.");
        bharat.setSettingsJson("{\"timezone\":\"Asia/Kolkata\",\"defaultRetryAttempts\":3,\"alertOnFailure\":true}");
        bharat = orgRepo.save(bharat);

        Organization vayu = new Organization();
        vayu.setName("Vayu FinOps India");
        vayu.setSlug("vayu-finops");
        vayu.setDescription("Secondary financial operations tenant demonstrating strict org isolation.");
        vayu.setSettingsJson("{\"timezone\":\"Asia/Kolkata\",\"defaultRetryAttempts\":4,\"alertOnFailure\":true}");
        vayu = orgRepo.save(vayu);

        // 3. Users (password: BharatFlow@2027)
        String hash = passwordEncoder.encode("BharatFlow@2027");
        User superAdmin = createUser(bharat, "ananya.kulkarni@nexflow.in", hash, "Ananya Kulkarni", "Chief Platform Architect", Set.of(superAdminRole));
        User admin = createUser(bharat, "rohan.deshmukh@nexflow.in", hash, "Rohan Deshmukh", "Workflow Administrator", Set.of(adminRole));
        User manager = createUser(bharat, "priya.sharma@nexflow.in", hash, "Priya Sharma", "SRE & Workflow Manager", Set.of(managerRole));
        User operator = createUser(bharat, "vikram.nair@nexflow.in", hash, "Vikram Nair", "Operations Specialist", Set.of(operatorRole));
        createUser(vayu, "meera.patel@vayufinops.in", hash, "Meera Patel", "Vayu Tenant Admin", Set.of(adminRole));

        // 4. Retry Policies
        RetryPolicy fastTransient = savePolicy(null, "Fast Transient (3x / 1s / 2x)",
                "Best for idempotent internal microservices and fast RPC calls.", 3, 1000L, 2.0, 15000L,
                "TRANSIENT_SERVICE_ERROR,TIMEOUT");
        RetryPolicy resilientPayment = savePolicy(bharat, "Resilient Payment (4x / 2s / 2.5x)",
                "Exponential backoff policy tuned for external payment gateways.", 4, 2000L, 2.5, 45000L,
                "GATEWAY_TIMEOUT,RATE_LIMITED,STOCK_LOCK_CONFLICT");
        RetryPolicy strictNoRetry = savePolicy(null, "Strict No-Retry (1x)",
                "Fails fast for non-retryable compliance or irreversible operations.", 1, 1000L, 1.0, 1000L, "");

        // 5. Workflows
        // Workflow 1: Order Fulfillment Pipeline (parallel DAG branches + compensation!)
        Workflow orderWf = new Workflow();
        orderWf.setOrganization(bharat);
        orderWf.setCode("ORDER-FULFILLMENT");
        orderWf.setName("Order Fulfillment Pipeline");
        orderWf.setDescription("End-to-end e-commerce order orchestration with parallel inventory and fraud checks, invoice generation, and customer notification.");
        orderWf.setCategory("Commerce");
        orderWf.setStatus(WorkflowStatus.ACTIVE);
        orderWf.setCurrentVersionNumber(2);
        orderWf.setDefaultRetryPolicy(resilientPayment);
        orderWf.setCreatedBy(admin);
        orderWf.setUpdatedBy(admin);
        orderWf = workflowRepo.save(orderWf);

        // v1 archived snapshot
        WorkflowVersion orderV1 = createVersion(orderWf, 1, WorkflowVersionStatus.ARCHIVED,
                "Initial linear checkout pipeline", "a19d44e2b8f01234", admin, Instant.now().minus(14, ChronoUnit.DAYS));
        WorkflowStep v1s1 = addStep(orderV1, "ORDER_CREATED", "Order Created", 1, StepType.AUTOMATIC, "order.validate", "ORDER_CANCEL", fastTransient, null, null, List.of());
        WorkflowStep v1s2 = addStep(orderV1, "PAYMENT_VERIFY", "Payment Verification", 2, StepType.AUTOMATIC, "payment.verify", "PAYMENT_REFUND", resilientPayment, null, null, List.of(v1s1));
        addStep(orderV1, "NOTIFY", "Notification", 3, StepType.AUTOMATIC, "notification.dispatch", "NOTIFICATION_RETRACT", fastTransient, null, null, List.of(v1s2));
        versionRepo.save(orderV1);

        // v2 active DAG with parallel branches
        WorkflowVersion orderV2 = createVersion(orderWf, 2, WorkflowVersionStatus.PUBLISHED,
                "Added parallel Inventory Check & Fraud Risk Check plus Invoice Generation", "c7e3b9f1045a88d2", admin, Instant.now().minus(7, ChronoUnit.DAYS));
        WorkflowStep o1 = addStep(orderV2, "ORDER_CREATED", "Order Created", 1, StepType.AUTOMATIC, "order.validate", "ORDER_CANCEL", fastTransient, null, null, List.of());
        WorkflowStep o2 = addStep(orderV2, "PAYMENT_VERIFY", "Payment Verification", 2, StepType.AUTOMATIC, "payment.verify", "PAYMENT_REFUND", resilientPayment, null, null, List.of(o1));
        WorkflowStep o3a = addStep(orderV2, "INVENTORY_CHECK", "Inventory Check", 3, StepType.AUTOMATIC, "inventory.reserve", "INVENTORY_RELEASE", fastTransient, null, null, List.of(o2));
        WorkflowStep o3b = addStep(orderV2, "FRAUD_CHECK", "Fraud Risk Check", 3, StepType.AUTOMATIC, "fraud.score", "FRAUD_FLAG_CLEAR", fastTransient, null, null, List.of(o2));
        WorkflowStep o4 = addStep(orderV2, "INVOICE_GEN", "Invoice Generation", 4, StepType.AUTOMATIC, "invoice.generate", "INVOICE_VOID", fastTransient, null, null, List.of(o3a, o3b));
        addStep(orderV2, "NOTIFICATION", "Notification", 5, StepType.AUTOMATIC, "notification.dispatch", "NOTIFICATION_RETRACT", fastTransient, null, null, List.of(o4));
        orderV2 = versionRepo.saveAndFlush(orderV2);

        // Workflow 2: Customer Onboarding & KYC (Manual Operator Step)
        Workflow kycWf = new Workflow();
        kycWf.setOrganization(bharat);
        kycWf.setCode("CUSTOMER-KYC");
        kycWf.setName("Customer Onboarding & KYC");
        kycWf.setDescription("Regulated onboarding workflow combining automated intake checks with a manual compliance verification step assigned to Operators.");
        kycWf.setCategory("Compliance");
        kycWf.setStatus(WorkflowStatus.ACTIVE);
        kycWf.setCurrentVersionNumber(1);
        kycWf.setDefaultRetryPolicy(fastTransient);
        kycWf.setCreatedBy(admin);
        kycWf.setUpdatedBy(admin);
        kycWf = workflowRepo.save(kycWf);

        WorkflowVersion kycV1 = createVersion(kycWf, 1, WorkflowVersionStatus.PUBLISHED,
                "Initial KYC pipeline with manual document review", "f280c19d771b55aa", admin, Instant.now().minus(10, ChronoUnit.DAYS));
        WorkflowStep k1 = addStep(kycV1, "INTAKE_VALIDATE", "Intake Validation", 1, StepType.AUTOMATIC, "kyc.intake", "KYC_CASE_CLOSE", fastTransient, null, null, List.of());
        WorkflowStep k2 = addStep(kycV1, "DOC_REVIEW", "Document Verification", 2, StepType.MANUAL, null, "KYC_CASE_CLOSE", strictNoRetry, "OPERATOR", operator, List.of(k1));
        WorkflowStep k3 = addStep(kycV1, "CREDIT_CHECK", "Credit Risk Check", 3, StepType.AUTOMATIC, "credit.check", "CREDIT_HOLD_RELEASE", fastTransient, null, null, List.of(k2));
        WorkflowStep k4 = addStep(kycV1, "ACCOUNT_PROVISION", "Account Provisioning", 4, StepType.AUTOMATIC, "account.provision", "ACCOUNT_DEPROVISION", resilientPayment, null, null, List.of(k3));
        addStep(kycV1, "WELCOME_NOTIFY", "Welcome Notification", 5, StepType.AUTOMATIC, "notification.dispatch", "NOTIFICATION_RETRACT", fastTransient, null, null, List.of(k4));
        kycV1 = versionRepo.saveAndFlush(kycV1);

        // Workflow 3: Nightly Revenue Reconciliation (Scheduled cron)
        Workflow reconWf = new Workflow();
        reconWf.setOrganization(bharat);
        reconWf.setCode("REVENUE-RECON");
        reconWf.setName("Nightly Revenue Reconciliation");
        reconWf.setDescription("Automated daily ledger extraction, balance verification, tax summary generation, and immutable archive.");
        reconWf.setCategory("Finance");
        reconWf.setStatus(WorkflowStatus.ACTIVE);
        reconWf.setCurrentVersionNumber(1);
        reconWf.setScheduleCron("0 0 2 * * *");
        reconWf.setScheduleEnabled(true);
        reconWf.setLastScheduledAt(Instant.now().minus(1, ChronoUnit.DAYS));
        reconWf.setDefaultRetryPolicy(fastTransient);
        reconWf.setCreatedBy(admin);
        reconWf.setUpdatedBy(admin);
        reconWf = workflowRepo.save(reconWf);

        WorkflowVersion reconV1 = createVersion(reconWf, 1, WorkflowVersionStatus.PUBLISHED,
                "Scheduled 02:00 IST financial reconciliation", "99ac3f7212b6e100", admin, Instant.now().minus(9, ChronoUnit.DAYS));
        WorkflowStep r1 = addStep(reconV1, "LEDGER_EXTRACT", "Extract Ledger", 1, StepType.AUTOMATIC, "ledger.extract", "EXTRACT_PURGE", fastTransient, null, null, List.of());
        WorkflowStep r2 = addStep(reconV1, "BALANCE_RECON", "Validate Balances", 2, StepType.AUTOMATIC, "balance.reconcile", "RECON_MARK_STALE", fastTransient, null, null, List.of(r1));
        WorkflowStep r3 = addStep(reconV1, "TAX_SUMMARY", "Generate Tax Summary", 3, StepType.AUTOMATIC, "tax.summarize", "TAX_SUMMARY_VOID", fastTransient, null, null, List.of(r2));
        WorkflowStep r4 = addStep(reconV1, "ARCHIVE_REPORT", "Archive Report", 4, StepType.AUTOMATIC, "report.archive", "ARCHIVE_DELETE", resilientPayment, null, null, List.of(r3));
        addStep(reconV1, "FINANCE_NOTIFY", "Notify Finance", 5, StepType.AUTOMATIC, "notification.dispatch", "NOTIFICATION_RETRACT", fastTransient, null, null, List.of(r4));
        reconV1 = versionRepo.saveAndFlush(reconV1);

        // Workflow 4: Draft workflow
        Workflow refundWf = new Workflow();
        refundWf.setOrganization(bharat);
        refundWf.setCode("REFUND-RECOVERY");
        refundWf.setName("Refund & Chargeback Recovery");
        refundWf.setDescription("Draft template for handling disputed chargebacks and executing audited refunds.");
        refundWf.setCategory("Finance");
        refundWf.setStatus(WorkflowStatus.DRAFT);
        refundWf.setCurrentVersionNumber(1);
        refundWf.setDefaultRetryPolicy(resilientPayment);
        refundWf.setCreatedBy(admin);
        refundWf.setUpdatedBy(admin);
        refundWf = workflowRepo.save(refundWf);

        WorkflowVersion refundV1 = createVersion(refundWf, 1, WorkflowVersionStatus.DRAFT,
                "Initial draft ready for designer editing", "3d10a24f88c219ef", admin, null);
        WorkflowStep rf1 = addStep(refundV1, "DISPUTE_INTAKE", "Dispute Intake", 1, StepType.AUTOMATIC, "order.validate", "ORDER_CANCEL", fastTransient, null, null, List.of());
        WorkflowStep rf2 = addStep(refundV1, "MANUAL_APPROVAL", "Finance Sign-off", 2, StepType.MANUAL, null, "NO_OP", strictNoRetry, "WORKFLOW_MANAGER", manager, List.of(rf1));
        addStep(refundV1, "REFUND_EXEC", "Execute Refund", 3, StepType.AUTOMATIC, "refund.execute", "REFUND_REVERT", resilientPayment, null, null, List.of(rf2));
        versionRepo.save(refundV1);

        // 6. Seed realistic historical executions over the past 6 days
        List<WorkflowStep> orderSteps = new ArrayList<>(orderV2.getSteps());
        List<WorkflowStep> kycSteps = new ArrayList<>(kycV1.getSteps());
        List<WorkflowStep> reconSteps = new ArrayList<>(reconV1.getSteps());

        seedCompletedExecution(orderWf, orderV2, bharat, manager, "EX-1001A", TriggerType.API, orderSteps,
                Instant.now().minus(5, ChronoUnit.DAYS), "{\"orderId\":\"ORD-88210\",\"amount\":34290.00,\"currency\":\"INR\"}", 1420L);
        seedCompletedExecution(reconWf, reconV1, bharat, null, "EX-1002B", TriggerType.SCHEDULED, reconSteps,
                Instant.now().minus(4, ChronoUnit.DAYS), "{\"window\":\"2026-12-26\",\"ledger\":\"INDIA\"}", 2180L);
        seedCompletedExecution(orderWf, orderV2, bharat, admin, "EX-1003C", TriggerType.MANUAL, orderSteps,
                Instant.now().minus(3, ChronoUnit.DAYS), "{\"orderId\":\"ORD-88401\",\"amount\":91900.00,\"currency\":\"INR\"}", 1640L);
        seedCompletedExecution(reconWf, reconV1, bharat, null, "EX-1004D", TriggerType.SCHEDULED, reconSteps,
                Instant.now().minus(2, ChronoUnit.DAYS), "{\"window\":\"2026-12-28\",\"ledger\":\"INDIA\"}", 1995L);
        seedCompletedExecution(orderWf, orderV2, bharat, manager, "EX-1005E", TriggerType.API, orderSteps,
                Instant.now().minus(1, ChronoUnit.DAYS), "{\"orderId\":\"ORD-88712\",\"amount\":7499.00,\"currency\":\"INR\"}", 1210L);
        seedCompletedExecution(kycWf, kycV1, bharat, admin, "EX-1006F", TriggerType.MANUAL, kycSteps,
                Instant.now().minus(18, ChronoUnit.HOURS), "{\"applicant\":\"Swadesh Retail Pvt. Ltd.\",\"tier\":\"ENTERPRISE\"}", 8420L);
        seedCompletedExecution(orderWf, orderV2, bharat, manager, "EX-1007G", TriggerType.API, orderSteps,
                Instant.now().minus(6, ChronoUnit.HOURS), "{\"orderId\":\"ORD-89004\",\"amount\":62500.00,\"currency\":\"INR\"}", 1380L);
        seedCompletedExecution(reconWf, reconV1, bharat, null, "EX-1008H", TriggerType.SCHEDULED, reconSteps,
                Instant.now().minus(3, ChronoUnit.HOURS), "{\"window\":\"2026-12-30\",\"ledger\":\"INDIA\"}", 2040L);

        // Failed execution (for Failed Tasks recovery console!)
        WorkflowExecution failedExec = seedFailedExecution(orderWf, orderV2, bharat, manager, "EX-1009F",
                orderSteps, 2, "GATEWAY_TIMEOUT", "Payment gateway timed out after 4 retry attempts (HTTP 504).",
                Instant.now().minus(2, ChronoUnit.HOURS));

        // Second failed execution at Invoice Generation
        seedFailedExecution(orderWf, orderV2, bharat, admin, "EX-1010F",
                orderSteps, 4, "TEMPLATE_ENGINE_ERROR", "Invoice PDF renderer unavailable during peak batch.",
                Instant.now().minus(50, ChronoUnit.MINUTES));

        // Compensated execution (demonstrates Saga rollback history)
        seedCompensatedExecution(orderWf, orderV2, bharat, manager, "EX-1011C", orderSteps,
                Instant.now().minus(8, ChronoUnit.HOURS));

        // Waiting Manual execution (Operator queue!)
        WorkflowExecution waitingExec = seedWaitingManualExecution(kycWf, kycV1, bharat, admin, operator,
                "EX-1012M", kycSteps, Instant.now().minus(25, ChronoUnit.MINUTES));

        // 7. Audit Logs
        seedAudit(bharat, superAdmin, "ORG_CREATED", "ORGANIZATION", String.valueOf(bharat.getId()),
                "Provisioned organization Bharat Commerce Pvt. Ltd.", Instant.now().minus(15, ChronoUnit.DAYS));
        seedAudit(bharat, admin, "WORKFLOW_CREATED", "WORKFLOW", String.valueOf(orderWf.getId()),
                "Created workflow Order Fulfillment Pipeline (ORDER-FULFILLMENT) v1", Instant.now().minus(14, ChronoUnit.DAYS));
        seedAudit(bharat, admin, "WORKFLOW_UPDATED", "WORKFLOW", String.valueOf(orderWf.getId()),
                "Published v2 with parallel Inventory Check & Fraud Risk Check DAG branches", Instant.now().minus(7, ChronoUnit.DAYS));
        seedAudit(bharat, admin, "WORKFLOW_ACTIVATED", "WORKFLOW", String.valueOf(kycWf.getId()),
                "Activated Customer Onboarding & KYC workflow v1", Instant.now().minus(10, ChronoUnit.DAYS));
        seedAudit(bharat, manager, "EXECUTION_COMPENSATED", "EXECUTION", "EX-1011C",
                "Executed reverse-order compensation on PAYMENT_VERIFY & INVENTORY_CHECK", Instant.now().minus(8, ChronoUnit.HOURS));
        seedAudit(bharat, manager, "EXECUTION_STARTED", "EXECUTION", "EX-1009F",
                "Triggered Order Fulfillment Pipeline v2 for ORD-89122", Instant.now().minus(2, ChronoUnit.HOURS));
        seedAudit(bharat, admin, "USER_CREATED", "USER", String.valueOf(operator.getId()),
                "Assigned OPERATOR role to vikram.nair@nexflow.in", Instant.now().minus(12, ChronoUnit.DAYS));

        // 8. In-app Notifications
        for (User recipient : List.of(superAdmin, admin, manager)) {
            Notification n1 = new Notification();
            n1.setOrganization(bharat);
            n1.setRecipient(recipient);
            n1.setSeverity(NotificationSeverity.ERROR);
            n1.setType(NotificationType.WORKFLOW_FAILED);
            n1.setTitle("Workflow Failed: Order Fulfillment Pipeline");
            n1.setMessage("EX-1009F failed at Payment Verification (GATEWAY_TIMEOUT) after 4 attempts. Manual retry available.");
            n1.setLinkPath("/executions/" + failedExec.getId());
            notificationRepo.save(n1);

            Notification n2 = new Notification();
            n2.setOrganization(bharat);
            n2.setRecipient(recipient);
            n2.setSeverity(NotificationSeverity.WARNING);
            n2.setType(NotificationType.WORKFLOW_COMPENSATED);
            n2.setTitle("Saga Compensation Completed");
            n2.setMessage("EX-1011C reversed completed inventory & payment steps cleanly.");
            n2.setLinkPath("/executions");
            n2.setRead(true);
            n2.setReadAt(Instant.now().minus(6, ChronoUnit.HOURS));
            notificationRepo.save(n2);
        }

        Notification opTask = new Notification();
        opTask.setOrganization(bharat);
        opTask.setRecipient(operator);
        opTask.setSeverity(NotificationSeverity.INFO);
        opTask.setType(NotificationType.MANUAL_TASK_ASSIGNED);
        opTask.setTitle("Manual Task Assigned: Document Verification");
        opTask.setMessage("KYC execution EX-1012M is awaiting your document review and approval.");
        opTask.setLinkPath("/failed-tasks?tab=manual");
        notificationRepo.save(opTask);

        log.info("NexFlow seed complete (waitingExec={}, failedExec={}).", waitingExec.getExecutionKey(), failedExec.getExecutionKey());
    }

    private Role ensureRole(RoleName name, String description) {
        return roleRepo.findByName(name).orElseGet(() -> roleRepo.save(new Role(name, description)));
    }

    private User createUser(Organization org, String email, String hash, String name, String title, Set<Role> roles) {
        User u = new User();
        u.setOrganization(org);
        u.setEmail(email);
        u.setPasswordHash(hash);
        u.setFullName(name);
        u.setJobTitle(title);
        u.setRoles(roles);
        u.setActive(true);
        return userRepo.save(u);
    }

    private RetryPolicy savePolicy(Organization org, String name, String desc, int maxAttempts,
                                   long initialMs, double mult, long maxMs, String retryableErrors) {
        RetryPolicy rp = new RetryPolicy();
        rp.setOrganization(org);
        rp.setName(name);
        rp.setDescription(desc);
        rp.setMaxAttempts(maxAttempts);
        rp.setInitialDelayMs(initialMs);
        rp.setBackoffMultiplier(mult);
        rp.setMaxDelayMs(maxMs);
        rp.setRetryableErrors(retryableErrors);
        return retryPolicyRepo.save(rp);
    }

    private WorkflowVersion createVersion(Workflow wf, int num, WorkflowVersionStatus status, String note,
                                          String checksum, User creator, Instant publishedAt) {
        WorkflowVersion v = new WorkflowVersion();
        v.setWorkflow(wf);
        v.setVersionNumber(num);
        v.setStatus(status);
        v.setChangeNote(note);
        v.setDefinitionChecksum(checksum);
        v.setCreatedBy(creator);
        v.setPublishedAt(publishedAt);
        return versionRepo.save(v);
    }

    private WorkflowStep addStep(WorkflowVersion ver, String code, String name, int order, StepType type,
                                 String handler, String compensation, RetryPolicy policy, String assignedRole,
                                 User assignedUser, List<WorkflowStep> deps) {
        WorkflowStep s = new WorkflowStep();
        s.setWorkflowVersion(ver);
        s.setStepCode(code);
        s.setName(name);
        s.setStepOrder(order);
        s.setStepType(type);
        s.setHandlerKey(handler);
        s.setCompensationAction(compensation);
        s.setTimeoutSeconds(60);
        s.setRetryPolicy(policy);
        s.setAssignedRole(assignedRole);
        s.setAssignedUser(assignedUser);
        s.getDependsOn().addAll(deps);
        ver.getSteps().add(s);
        return s;
    }

    private void seedCompletedExecution(Workflow wf, WorkflowVersion ver, Organization org, User by,
                                        String key, TriggerType trigger, List<WorkflowStep> steps,
                                        Instant start, String payload, long totalMs) {
        WorkflowExecution exec = new WorkflowExecution();
        exec.setExecutionKey(key);
        exec.setWorkflow(wf);
        exec.setWorkflowVersion(ver);
        exec.setOrganization(org);
        exec.setTriggeredBy(by);
        exec.setTriggerType(trigger);
        exec.setStatus(ExecutionStatus.COMPLETED);
        exec.setIdempotencyKey("IDEM-" + key);
        exec.setContextJson(payload);
        exec.setStartedAt(start);
        exec.setCompletedAt(start.plusMillis(totalMs));
        exec.setDurationMs(totalMs);
        exec = executionRepo.save(exec);

        long perStep = Math.max(120L, totalMs / Math.max(1, steps.size()));
        Instant cursor = start;
        for (WorkflowStep step : steps) {
            TaskExecution te = new TaskExecution();
            te.setExecution(exec);
            te.setStep(step);
            te.setStatus(TaskStatus.COMPLETED);
            te.setIdempotencyKey(key + ":" + step.getStepCode() + ":v" + ver.getVersionNumber());
            te.setAttemptCount(1);
            te.setMaxAttempts(step.getRetryPolicy() != null ? step.getRetryPolicy().getMaxAttempts() : 3);
            te.setInputJson(payload);
            te.setOutputJson("{\"status\":\"OK\",\"step\":\"" + step.getStepCode() + "\",\"receipt\":\"" + key + "-" + step.getStepOrder() + "\"}");
            te.setStartedAt(cursor);
            te.setCompletedAt(cursor.plusMillis(perStep));
            te.setDurationMs(perStep);
            taskExecRepo.save(te);
            cursor = cursor.plusMillis(perStep);
        }
        saveLog(exec, null, "INFO", "ENGINE", "Execution " + key + " completed all " + steps.size() + " steps in " + totalMs + " ms.", start.plusMillis(totalMs));
    }

    private WorkflowExecution seedFailedExecution(Workflow wf, WorkflowVersion ver, Organization org, User by,
                                                  String key, List<WorkflowStep> steps, int failAtOrder,
                                                  String failType, String failMsg, Instant start) {
        WorkflowExecution exec = new WorkflowExecution();
        exec.setExecutionKey(key);
        exec.setWorkflow(wf);
        exec.setWorkflowVersion(ver);
        exec.setOrganization(org);
        exec.setTriggeredBy(by);
        exec.setTriggerType(TriggerType.API);
        exec.setStatus(ExecutionStatus.FAILED);
        exec.setIdempotencyKey("IDEM-" + key);
        exec.setContextJson("{\"orderId\":\"ORD-89122\",\"amount\":44900.00,\"currency\":\"INR\"}");
        exec.setErrorSummary(failMsg);
        exec.setStartedAt(start);
        exec.setCompletedAt(start.plusSeconds(18));
        exec.setDurationMs(18400L);
        exec = executionRepo.save(exec);

        for (WorkflowStep step : steps) {
            TaskExecution te = new TaskExecution();
            te.setExecution(exec);
            te.setStep(step);
            te.setIdempotencyKey(key + ":" + step.getStepCode() + ":v" + ver.getVersionNumber());
            int maxAtt = step.getRetryPolicy() != null ? step.getRetryPolicy().getMaxAttempts() : 3;
            te.setMaxAttempts(maxAtt);
            if (step.getStepOrder() < failAtOrder) {
                te.setStatus(TaskStatus.COMPLETED);
                te.setAttemptCount(1);
                te.setOutputJson("{\"status\":\"OK\",\"step\":\"" + step.getStepCode() + "\"}");
                te.setStartedAt(start);
                te.setCompletedAt(start.plusMillis(310));
                te.setDurationMs(310L);
                taskExecRepo.save(te);
            } else if (step.getStepOrder() == failAtOrder && (failAtOrder != 3 || "INVENTORY_CHECK".equals(step.getStepCode()))) {
                te.setStatus(TaskStatus.FAILED);
                te.setAttemptCount(maxAtt);
                te.setFailureType(failType);
                te.setErrorMessage(failMsg);
                te.setStartedAt(start.plusMillis(320));
                te.setCompletedAt(start.plusSeconds(18));
                te.setDurationMs(17800L);
                te = taskExecRepo.save(te);
                for (int a = 1; a <= maxAtt; a++) {
                    RetryAttempt ra = new RetryAttempt();
                    ra.setTaskExecution(te);
                    ra.setAttemptNumber(a);
                    ra.setStatus(a == maxAtt ? "FAILED" : "RETRY_SCHEDULED");
                    ra.setTriggerSource(a == 1 ? "INITIAL" : "AUTO_BACKOFF");
                    ra.setDelayAppliedMs(a == maxAtt ? 0L : (long) (1000L * Math.pow(2, a - 1)));
                    ra.setErrorMessage(failMsg);
                    ra.setExecutedAt(start.plusSeconds(a * 4L));
                    retryAttemptRepo.save(ra);
                }
                saveLog(exec, te, "ERROR", "RETRY", "Step '" + step.getName() + "' exhausted " + maxAtt + " retries: " + failMsg, start.plusSeconds(18));
            } else {
                te.setStatus(TaskStatus.PENDING);
                taskExecRepo.save(te);
            }
        }
        return exec;
    }

    private void seedCompensatedExecution(Workflow wf, WorkflowVersion ver, Organization org, User by,
                                          String key, List<WorkflowStep> steps, Instant start) {
        WorkflowExecution exec = new WorkflowExecution();
        exec.setExecutionKey(key);
        exec.setWorkflow(wf);
        exec.setWorkflowVersion(ver);
        exec.setOrganization(org);
        exec.setTriggeredBy(by);
        exec.setTriggerType(TriggerType.API);
        exec.setStatus(ExecutionStatus.COMPENSATED);
        exec.setIdempotencyKey("IDEM-" + key);
        exec.setContextJson("{\"orderId\":\"ORD-88901\",\"amount\":24900.00,\"currency\":\"INR\"}");
        exec.setErrorSummary("Compensated cleanly after invoice generation failed.");
        exec.setStartedAt(start);
        exec.setCompletedAt(start.plusSeconds(6));
        exec.setDurationMs(6200L);
        exec = executionRepo.save(exec);

        for (WorkflowStep step : steps) {
            TaskExecution te = new TaskExecution();
            te.setExecution(exec);
            te.setStep(step);
            te.setIdempotencyKey(key + ":" + step.getStepCode() + ":v" + ver.getVersionNumber());
            if (step.getStepOrder() <= 3) {
                te.setStatus(TaskStatus.COMPENSATED);
                te.setAttemptCount(1);
                te.setCompensated(true);
                te.setCompensationOutput(step.getCompensationAction() + " executed successfully.");
                te.setStartedAt(start);
                te.setCompletedAt(start.plusMillis(420));
                te.setDurationMs(420L);
            } else {
                te.setStatus(TaskStatus.SKIPPED);
            }
            taskExecRepo.save(te);
        }
        saveLog(exec, null, "WARN", "COMPENSATION", "Reverse-order Saga compensation finished for 4 completed step(s).", start.plusSeconds(6));
    }

    private WorkflowExecution seedWaitingManualExecution(Workflow wf, WorkflowVersion ver, Organization org,
                                                         User by, User operator, String key,
                                                         List<WorkflowStep> steps, Instant start) {
        WorkflowExecution exec = new WorkflowExecution();
        exec.setExecutionKey(key);
        exec.setWorkflow(wf);
        exec.setWorkflowVersion(ver);
        exec.setOrganization(org);
        exec.setTriggeredBy(by);
        exec.setTriggerType(TriggerType.MANUAL);
        exec.setStatus(ExecutionStatus.WAITING_MANUAL);
        exec.setIdempotencyKey("IDEM-" + key);
        exec.setContextJson("{\"applicant\":\"Surya Logistics Pvt. Ltd.\",\"country\":\"IN\",\"tier\":\"ENTERPRISE\"}");
        exec.setStartedAt(start);
        exec = executionRepo.save(exec);

        for (WorkflowStep step : steps) {
            TaskExecution te = new TaskExecution();
            te.setExecution(exec);
            te.setStep(step);
            te.setIdempotencyKey(key + ":" + step.getStepCode() + ":v" + ver.getVersionNumber());
            if (step.getStepOrder() == 1) {
                te.setStatus(TaskStatus.COMPLETED);
                te.setAttemptCount(1);
                te.setOutputJson("{\"checksumValid\":true,\"documentsCount\":4}");
                te.setStartedAt(start);
                te.setCompletedAt(start.plusMillis(260));
                te.setDurationMs(260L);
            } else if (step.getStepOrder() == 2) {
                te.setStatus(TaskStatus.WAITING_MANUAL);
                te.setAssignedUser(operator);
                te.setStartedAt(start.plusMillis(300));
            } else {
                te.setStatus(TaskStatus.PENDING);
            }
            taskExecRepo.save(te);
        }
        saveLog(exec, null, "INFO", "MANUAL", "Waiting on Operator " + operator.getEmail() + " for Document Verification.", start.plusSeconds(1));
        return exec;
    }

    private void saveLog(WorkflowExecution exec, TaskExecution te, String level, String category, String msg, Instant at) {
        TaskLog tl = new TaskLog();
        tl.setExecution(exec);
        tl.setTaskExecution(te);
        tl.setLevel(level);
        tl.setCategory(category);
        tl.setMessage(msg);
        tl.setCreatedAt(at);
        taskLogRepo.save(tl);
    }

    private void seedAudit(Organization org, User actor, String action, String entityType,
                           String entityId, String summary, Instant at) {
        AuditLog a = new AuditLog();
        a.setOrganization(org);
        a.setActorUserId(actor.getId());
        a.setActorEmail(actor.getEmail());
        a.setAction(action);
        a.setEntityType(entityType);
        a.setEntityId(entityId);
        a.setSummary(summary);
        a.setCreatedAt(at);
        auditLogRepo.save(a);
    }
}
