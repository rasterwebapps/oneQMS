package com.oneqms.routingpolicy;

import static org.assertj.core.api.Assertions.assertThat;

import com.oneqms.routingpolicy.domain.PriorityScoringEngine;
import com.oneqms.routingpolicy.domain.PriorityScoringEngine.ScoringWeights;
import com.oneqms.routingpolicy.domain.PriorityScoringEngine.StageFactors;
import org.junit.jupiter.api.Test;

class PriorityScoringEngineTest {

    private final PriorityScoringEngine engine = new PriorityScoringEngine();

    @Test
    void computesDeterministicPriorityAndStarvationAging() {
        ScoringWeights defaults = ScoringWeights.balancedDefaults();

        int freshGeneral = engine.calculateEffectiveScore(
            new StageFactors(10, 0, false, false, 60), defaults
        );
        int agedGeneralAfter45Min = engine.calculateEffectiveScore(
            new StageFactors(10, 0, false, false, 2700), defaults
        );
        int freshSeniorAppointment = engine.calculateEffectiveScore(
            new StageFactors(20, 0, false, true, 60), defaults
        );
        int emergencyToken = engine.calculateEffectiveScore(
            new StageFactors(10, 0, true, false, 0), defaults
        );

        assertThat(freshGeneral).isEqualTo(10);
        // 2700s / 300s = 9 aging steps * 5 = +45 -> total 55 (overtakes fresh 50-pt appointment!)
        assertThat(agedGeneralAfter45Min).isEqualTo(55);
        assertThat(freshSeniorAppointment).isEqualTo(50);
        assertThat(agedGeneralAfter45Min).isGreaterThan(freshSeniorAppointment);
        assertThat(emergencyToken).isEqualTo(510);
    }
}
