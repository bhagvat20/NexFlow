package com.nexflow.domain;

import com.nexflow.domain.entity.RetryPolicy;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RetryPolicyTest {

    @Test
    void calculatesExponentialBackoffAndRespectsMaxCap() {
        RetryPolicy policy = new RetryPolicy();
        policy.setInitialDelayMs(1000L);
        policy.setBackoffMultiplier(2.0);
        policy.setMaxDelayMs(5000L);

        assertThat(policy.calculateDelayMs(1)).isEqualTo(1000L);
        assertThat(policy.calculateDelayMs(2)).isEqualTo(2000L);
        assertThat(policy.calculateDelayMs(3)).isEqualTo(4000L);
        assertThat(policy.calculateDelayMs(4)).isEqualTo(5000L);
        assertThat(policy.calculateDelayMs(5)).isEqualTo(5000L);
    }
}
