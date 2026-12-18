package com.oneqms.tokenengine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.oneqms.shared.QmsException;
import com.oneqms.tokenengine.domain.JourneyStatus;
import com.oneqms.tokenengine.domain.StageStatus;
import com.oneqms.tokenengine.domain.TokenStateMachine;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class TokenStateMachineTest {

    @Test
    void allowsValidStageTransitionsAndRejectsIllegalOnes() {
        TokenStateMachine.assertValidStageTransition(StageStatus.WAITING, StageStatus.CALLED);
        TokenStateMachine.assertValidStageTransition(StageStatus.CALLED, StageStatus.SERVING);
        TokenStateMachine.assertValidStageTransition(StageStatus.SERVING, StageStatus.COMPLETED);
        TokenStateMachine.assertValidStageTransition(StageStatus.SKIPPED, StageStatus.WAITING);

        assertThatThrownBy(() ->
            TokenStateMachine.assertValidStageTransition(StageStatus.COMPLETED, StageStatus.WAITING)
        )
            .isInstanceOf(QmsException.class)
            .satisfies(ex -> {
                assertThat(((QmsException) ex).getStatus()).isEqualTo(HttpStatus.CONFLICT);
                assertThat(((QmsException) ex).getErrorCode()).isEqualTo("INVALID_STATE_TRANSITION");
            });
    }

    @Test
    void roamingGlobalTokenTransitionsToActiveIdleUntilExplicitlyClosed() {
        JourneyStatus afterArea1 = TokenStateMachine.deriveJourneyStatus(
            List.of(StageStatus.COMPLETED), true, false
        );
        assertThat(afterArea1).isEqualTo(JourneyStatus.ACTIVE_IDLE);

        JourneyStatus afterArea2Enqueued = TokenStateMachine.deriveJourneyStatus(
            List.of(StageStatus.COMPLETED, StageStatus.WAITING), true, false
        );
        assertThat(afterArea2Enqueued).isEqualTo(JourneyStatus.IN_PROGRESS);

        JourneyStatus explicitlyClosed = TokenStateMachine.deriveJourneyStatus(
            List.of(StageStatus.COMPLETED, StageStatus.COMPLETED), true, true
        );
        assertThat(explicitlyClosed).isEqualTo(JourneyStatus.COMPLETED);

        JourneyStatus standardSingleService = TokenStateMachine.deriveJourneyStatus(
            List.of(StageStatus.COMPLETED), false, false
        );
        assertThat(standardSingleService).isEqualTo(JourneyStatus.COMPLETED);
    }
}
