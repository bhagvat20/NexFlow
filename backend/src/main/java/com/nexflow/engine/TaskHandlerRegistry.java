package com.nexflow.engine;

import com.nexflow.dto.WorkflowDtos.HandlerInfoDto;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.*;

@Component
public class TaskHandlerRegistry {

    public record HandlerExecutionResult(boolean success, Map<String, Object> output, String errorMessage, String failureType, boolean retryable) {}

    private final Map<String, HandlerInfoDto> catalog = new LinkedHashMap<>();

    public TaskHandlerRegistry() {
        register("order.validate", "Order Validation", "Commerce",
                "Validates order schema, customer eligibility, and line-item totals.", "ORDER_CANCEL");
        register("payment.verify", "Payment Verification", "Finance",
                "Authorizes and captures payment via gateway with idempotency receipt.", "PAYMENT_REFUND");
        register("inventory.reserve", "Inventory Reservation", "Supply Chain",
                "Reserves SKU stock across fulfillment warehouses atomically.", "INVENTORY_RELEASE");
        register("fraud.score", "Fraud Risk Check", "Risk",
                "Evaluates real-time velocity and risk heuristics on the transaction.", "FRAUD_FLAG_CLEAR");
        register("invoice.generate", "Invoice Generation", "Finance",
                "Generates compliant PDF/JSON tax invoice and ledger reference.", "INVOICE_VOID");
        register("notification.dispatch", "Notification Dispatch", "Messaging",
                "Sends email/SMS/webhook confirmation to customer or stakeholders.", "NOTIFICATION_RETRACT");
        register("kyc.intake", "KYC Intake Validator", "Compliance",
                "Validates identity submission completeness and checksum integrity.", "KYC_CASE_CLOSE");
        register("credit.check", "Credit Risk Evaluation", "Risk",
                "Scores applicant creditworthiness against policy thresholds.", "CREDIT_HOLD_RELEASE");
        register("account.provision", "Account Provisioning", "Platform",
                "Creates tenant workspace, API keys, and initial role bindings.", "ACCOUNT_DEPROVISION");
        register("ledger.extract", "Ledger Extract", "Finance",
                "Pulls settled journal entries for the reconciliation window.", "EXTRACT_PURGE");
        register("balance.reconcile", "Balance Reconciliation", "Finance",
                "Cross-checks ledger debits vs credits and flags variance.", "RECON_MARK_STALE");
        register("tax.summarize", "Tax Summary Generator", "Finance",
                "Aggregates regional VAT/GST totals for statutory filing.", "TAX_SUMMARY_VOID");
        register("report.archive", "Report Archival", "Storage",
                "Writes encrypted report snapshot to long-term audit storage.", "ARCHIVE_DELETE");
        register("refund.execute", "Refund Processor", "Finance",
                "Issues refund reversal against the original payment gateway ref.", "REFUND_REVERT");
        register("generic.http", "Generic HTTP/Webhook Task", "Integration",
                "Invokes an external REST endpoint with configurable timeout and retries.", "WEBHOOK_COMPENSATE");
    }

    private void register(String key, String label, String category, String description, String defaultComp) {
        catalog.put(key, new HandlerInfoDto(key, label, category, description, defaultComp));
    }

    public List<HandlerInfoDto> listHandlers() {
        return new ArrayList<>(catalog.values());
    }

    public Set<String> registeredKeys() {
        return catalog.keySet();
    }

    public HandlerExecutionResult execute(String handlerKey, String stepCode, String idempotencyKey,
                                          Map<String, Object> context, int attemptNumber, boolean simulateFailure) {
        long startNs = System.nanoTime();
        // Realistic short latency simulation (bounded so tests and demos stay snappy)
        try {
            Thread.sleep(180 + Math.abs(stepCode.hashCode() % 180));
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            return new HandlerExecutionResult(false, Map.of(), "Worker thread interrupted", "INTERRUPTED", true);
        }

        if (simulateFailure) {
            String failureType = switch (handlerKey == null ? "" : handlerKey) {
                case "payment.verify", "refund.execute" -> "GATEWAY_TIMEOUT";
                case "inventory.reserve" -> "STOCK_LOCK_CONFLICT";
                case "invoice.generate" -> "TEMPLATE_ENGINE_ERROR";
                case "notification.dispatch" -> "SMTP_UNAVAILABLE";
                default -> "TRANSIENT_SERVICE_ERROR";
            };
            return new HandlerExecutionResult(
                    false,
                    Map.of("idempotencyKey", idempotencyKey, "attempt", attemptNumber),
                    "Simulated upstream failure in handler '" + handlerKey + "' on attempt #" + attemptNumber,
                    failureType,
                    true
            );
        }

        String ref = handlerKey != null ? handlerKey.toUpperCase().replace('.', '_') : "TASK";
        Map<String, Object> output = new LinkedHashMap<>();
        output.put("handler", handlerKey != null ? handlerKey : "generic.http");
        output.put("receiptId", ref + "-" + Math.abs(idempotencyKey.hashCode()) % 1000000);
        output.put("idempotencyKey", idempotencyKey);
        output.put("processedAt", Instant.now().toString());
        output.put("attempt", attemptNumber);
        output.put("executionTimeMs", (System.nanoTime() - startNs) / 1_000_000L);
        if (context != null && context.containsKey("orderId")) {
            output.put("orderId", context.get("orderId"));
        }
        if ("payment.verify".equals(handlerKey)) {
            output.put("paymentStatus", "CAPTURED");
            output.put("amount", context != null ? context.getOrDefault("amount", 149.99) : 149.99);
            output.put("currency", context != null ? context.getOrDefault("currency", "USD") : "USD");
        } else if ("inventory.reserve".equals(handlerKey)) {
            output.put("warehouse", "WH-US-EAST-02");
            output.put("reserved", true);
        } else if ("fraud.score".equals(handlerKey)) {
            output.put("riskScore", 12);
            output.put("decision", "APPROVE");
        } else if ("invoice.generate".equals(handlerKey)) {
            output.put("invoiceNumber", "INV-2026-" + (1000 + Math.abs(idempotencyKey.hashCode()) % 8999));
        } else if ("notification.dispatch".equals(handlerKey)) {
            output.put("channel", "EMAIL");
            output.put("delivered", true);
        } else if ("balance.reconcile".equals(handlerKey)) {
            output.put("varianceAmount", 0.00);
            output.put("reconciled", true);
        }
        return new HandlerExecutionResult(true, output, null, null, false);
    }

    public String compensate(String compensationAction, String stepCode, String idempotencyKey) {
        String action = (compensationAction == null || compensationAction.isBlank())
                ? "NO_OP_ROLLBACK" : compensationAction;
        return action + " executed for step " + stepCode + " (idem=" + idempotencyKey + ") at " + Instant.now();
    }
}
