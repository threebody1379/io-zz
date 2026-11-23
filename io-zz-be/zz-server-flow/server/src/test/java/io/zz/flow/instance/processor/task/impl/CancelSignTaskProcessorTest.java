package io.zz.flow.instance.processor.task.impl;

import io.zz.flow.instance.entity.InstanceTask;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 撤回加签的筛选规则单测：谁能撤、能撤哪些。
 */
class CancelSignTaskProcessorTest {

    private static final Long SIGN_FROM = 1L;
    private static final Long SIGNER = 2L;

    @Test
    void shouldAllowSignFromToCancelPendingSign() {
        List<InstanceTask> records = List.of(sign(SIGNER, InstanceTask.Status.PENDING));

        List<InstanceTask> cancellable = CancelSignTaskProcessor
                .filterCancellableSigns(records, SIGN_FROM, List.of());

        assertEquals(1, cancellable.size());
    }

    @Test
    void shouldAllowSignerToCancelOwnSign() {
        List<InstanceTask> records = List.of(sign(SIGNER, InstanceTask.Status.PENDING));

        List<InstanceTask> cancellable = CancelSignTaskProcessor
                .filterCancellableSigns(records, SIGNER, List.of());

        assertEquals(1, cancellable.size());
    }

    @Test
    void shouldIgnoreOtherUsers() {
        List<InstanceTask> records = List.of(sign(SIGNER, InstanceTask.Status.PENDING));

        List<InstanceTask> cancellable = CancelSignTaskProcessor
                .filterCancellableSigns(records, 99L, List.of());

        assertTrue(cancellable.isEmpty());
    }

    @Test
    void shouldIgnoreHandledSign() {
        List<InstanceTask> records = List.of(sign(SIGNER, InstanceTask.Status.DONE));

        List<InstanceTask> cancellable = CancelSignTaskProcessor
                .filterCancellableSigns(records, SIGN_FROM, List.of());

        assertTrue(cancellable.isEmpty());
    }

    @Test
    void shouldIgnoreNonSignRecord() {
        InstanceTask origin = InstanceTask.builder()
                .id(1L)
                .assigneePersonId(SIGNER)
                .status(InstanceTask.Status.PENDING)
                .build();

        List<InstanceTask> cancellable = CancelSignTaskProcessor
                .filterCancellableSigns(List.of(origin), SIGN_FROM, List.of());

        assertTrue(cancellable.isEmpty());
    }

    @Test
    void shouldFilterByGivenUserIds() {
        List<InstanceTask> records = List.of(
                sign(SIGNER, InstanceTask.Status.PENDING),
                sign(3L, InstanceTask.Status.PENDING));

        List<InstanceTask> cancellable = CancelSignTaskProcessor
                .filterCancellableSigns(records, SIGN_FROM, List.of(3L));

        assertEquals(1, cancellable.size());
        assertEquals(3L, cancellable.get(0).getAssigneePersonId());
    }

    private static InstanceTask sign(Long assigneePersonId, InstanceTask.Status status) {
        return InstanceTask.builder()
                .id(assigneePersonId + 10)
                .assigneePersonId(assigneePersonId)
                .status(status)
                .signType(InstanceTask.SignType.PARALLEL)
                .signFromPersonId(SIGN_FROM)
                .build();
    }
}
