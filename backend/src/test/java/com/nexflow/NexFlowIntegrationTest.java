package com.nexflow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexflow.domain.entity.Organization;
import com.nexflow.domain.entity.RetryPolicy;
import com.nexflow.domain.entity.Role;
import com.nexflow.domain.entity.User;
import com.nexflow.domain.enums.RoleName;
import com.nexflow.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class NexFlowIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired OrganizationRepository orgRepo;
    @Autowired RoleRepository roleRepo;
    @Autowired UserRepository userRepo;
    @Autowired RetryPolicyRepository policyRepo;
    @Autowired WorkflowExecutionRepository execRepo;
    @Autowired PasswordEncoder passwordEncoder;

    private String adminToken;
    private String operatorToken;
    private Long strictPolicyId;

    @BeforeEach
    void setUp() throws Exception {
        if (userRepo.count() == 0) {
            Organization org = new Organization();
            org.setName("Test Org");
            org.setSlug("test-org");
            org = orgRepo.save(org);

            Role adminRole = roleRepo.save(new Role(RoleName.ADMIN, "Admin"));
            Role opRole = roleRepo.save(new Role(RoleName.OPERATOR, "Operator"));

            User admin = new User();
            admin.setOrganization(org);
            admin.setEmail("admin@test.io");
            admin.setPasswordHash(passwordEncoder.encode("Secret@123"));
            admin.setFullName("Test Admin");
            admin.setRoles(Set.of(adminRole));
            userRepo.save(admin);

            User op = new User();
            op.setOrganization(org);
            op.setEmail("op@test.io");
            op.setPasswordHash(passwordEncoder.encode("Secret@123"));
            op.setFullName("Test Operator");
            op.setRoles(Set.of(opRole));
            userRepo.save(op);

            RetryPolicy strict = new RetryPolicy();
            strict.setOrganization(org);
            strict.setName("No Retry");
            strict.setMaxAttempts(1);
            strict.setInitialDelayMs(100);
            strict.setBackoffMultiplier(1.0);
            strict.setMaxDelayMs(100);
            strictPolicyId = policyRepo.save(strict).getId();
        } else {
            strictPolicyId = policyRepo.findAll().get(0).getId();
        }

        adminToken = login("admin@test.io", "Secret@123");
        operatorToken = login("op@test.io", "Secret@123");
    }

    private String login(String email, String password) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").exists())
                .andExpect(jsonPath("$.refreshToken").exists())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("accessToken").asText();
    }

    @Test
    void unauthenticatedRequestsReturn401() throws Exception {
        mockMvc.perform(get("/api/v1/workflows"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void operatorCannotCreateWorkflowsOrViewAuditLogs() throws Exception {
        mockMvc.perform(get("/api/v1/audit-logs")
                        .header("Authorization", "Bearer " + operatorToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/workflows")
                        .header("Authorization", "Bearer " + operatorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void refreshTokenRotationWorksAndOldTokenIsRevoked() throws Exception {
        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin@test.io\",\"password\":\"Secret@123\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String oldRefresh = objectMapper.readTree(loginRes.getResponse().getContentAsString()).get("refreshToken").asText();

        // Rotate once -> OK
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + oldRefresh + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").exists());

        // Reuse old token -> 401
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + oldRefresh + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void workflowExecutionIdempotencyFailureRecoveryAndCompensation() throws Exception {
        String wfPayload = """
                {
                  "code": "TEST-ORDER-DAG",
                  "name": "Test Order DAG",
                  "category": "Commerce",
                  "defaultRetryPolicyId": %d,
                  "steps": [
                    {"stepCode":"ORDER","name":"Order Created","stepOrder":1,"stepType":"AUTOMATIC","handlerKey":"order.validate","compensationAction":"ORDER_CANCEL","timeoutSeconds":60,"dependsOnStepCodes":[]},
                    {"stepCode":"PAY","name":"Payment Verify","stepOrder":2,"stepType":"AUTOMATIC","handlerKey":"payment.verify","compensationAction":"PAYMENT_REFUND","timeoutSeconds":60,"dependsOnStepCodes":["ORDER"]},
                    {"stepCode":"INV","name":"Inventory Check","stepOrder":3,"stepType":"AUTOMATIC","handlerKey":"inventory.reserve","compensationAction":"INVENTORY_RELEASE","timeoutSeconds":60,"dependsOnStepCodes":["PAY"]},
                    {"stepCode":"FRAUD","name":"Fraud Check","stepOrder":3,"stepType":"AUTOMATIC","handlerKey":"fraud.score","compensationAction":"FRAUD_FLAG_CLEAR","timeoutSeconds":60,"dependsOnStepCodes":["PAY"]},
                    {"stepCode":"NOTIFY","name":"Notify","stepOrder":4,"stepType":"AUTOMATIC","handlerKey":"notification.dispatch","compensationAction":"NOTIFICATION_RETRACT","timeoutSeconds":60,"dependsOnStepCodes":["INV","FRAUD"]}
                  ]
                }
                """.formatted(strictPolicyId);

        MvcResult created = mockMvc.perform(post("/api/v1/workflows")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(wfPayload))
                .andExpect(status().isCreated())
                .andReturn();
        long wfId = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(post("/api/v1/workflows/" + wfId + "/activate")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        // Execute with explicit idempotency key
        MvcResult run1 = mockMvc.perform(post("/api/v1/workflows/" + wfId + "/execute")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idempotencyKey\":\"IDEM-TEST-001\",\"payload\":{\"orderId\":\"ORD-1\"}}"))
                .andExpect(status().isAccepted())
                .andReturn();
        long execId1 = objectMapper.readTree(run1.getResponse().getContentAsString()).get("id").asLong();

        // Duplicate execute with same idempotency key must return the SAME execution
        MvcResult run2 = mockMvc.perform(post("/api/v1/workflows/" + wfId + "/execute")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idempotencyKey\":\"IDEM-TEST-001\",\"payload\":{\"orderId\":\"ORD-1\"}}"))
                .andExpect(status().isAccepted())
                .andReturn();
        long execId2 = objectMapper.readTree(run2.getResponse().getContentAsString()).get("id").asLong();
        assertThat(execId2).isEqualTo(execId1);

        // Wait briefly for async DAG execution to complete
        String status1 = waitForTerminalStatus(execId1, 6000);
        assertThat(status1).isEqualTo("COMPLETED");

        // Trigger execution with simulated failure on PAY -> autoCompensate=true -> COMPENSATED
        MvcResult failRun = mockMvc.perform(post("/api/v1/workflows/" + wfId + "/execute")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idempotencyKey\":\"IDEM-FAIL-001\",\"simulateFailSteps\":[\"PAY\"],\"autoCompensateOnFailure\":true}"))
                .andExpect(status().isAccepted())
                .andReturn();
        long failExecId = objectMapper.readTree(failRun.getResponse().getContentAsString()).get("id").asLong();
        String failStatus = waitForTerminalStatus(failExecId, 6000);
        assertThat(failStatus).isEqualTo("COMPENSATED");

        // Verify dashboard summary returns real counts
        mockMvc.perform(get("/api/v1/dashboard/summary")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.successfulExecutions").value(1))
                .andExpect(jsonPath("$.compensatedExecutions").value(1));
    }

    private String waitForTerminalStatus(long execId, long timeoutMs) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            MvcResult res = mockMvc.perform(get("/api/v1/executions/" + execId)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode json = objectMapper.readTree(res.getResponse().getContentAsString());
            String st = json.get("status").asText();
            if ("COMPLETED".equals(st) || "FAILED".equals(st) || "COMPENSATED".equals(st) || "CANCELLED".equals(st)) {
                return st;
            }
            Thread.sleep(200);
        }
        return "TIMEOUT";
    }
}
