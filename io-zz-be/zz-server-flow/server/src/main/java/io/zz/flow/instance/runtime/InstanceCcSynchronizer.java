package io.zz.flow.instance.runtime;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.flow.instance.dao.InstanceCcMapper;
import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.entity.InstanceCc;
import io.zz.flow.instance.service.InstanceCcService;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 抄送记录同步器：把流程实例已流经的抄送节点落库为「抄送我的」记录。
 * <p>
 * 抄送节点在设计器中是 serviceTask（不产生人工任务），抄送人写在节点的
 * {@code flowable:field name="ccUsers"} 扩展字段里。同步规则：
 * <ol>
 * 1. 只处理引擎历史中已执行完成的抄送节点，未到达的分支不产生抄送；</ol>
 * 2. 按 (instanceId, nodeId, ccPersonId) 幂等，重复同步不会重复插入；</ol>
 * 3. 发起与每次审批推进后各同步一次，保证抄送随流程推进即时可见。</ol>
 * <p>
 * 写入统一走 {@link InstanceCcService#upsert}（补操作人、幂等、写库后发变更事件），
 * 本类与 Mapper 只负责查询；并行插入的唯一键竞态由服务层处理。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InstanceCcSynchronizer {

    /** 抄送人分隔符（设计器 ccUsers 为逗号分隔的人员ID） */
    private static final String USER_ID_DELIMITER = ",";

    private final ProcessRuntimeGateway runtimeGateway;
    private final InstanceCcMapper instanceCcMapper;
    private final InstanceCcService instanceCcService;

    /**
     * 同步流程实例的抄送记录。
     *
     * @param instance 流程实例（需带 id / flowableProcessInstanceId / flowableDefId）
     * @param operator 操作人（抄送记录的创建人）
     */
    public void syncCcRecords(Instance instance, WebOperator operator) {
        if (instance == null || instance.getId() == null
                || StringUtils.isBlank(instance.getFlowableProcessInstanceId())) {
            return;
        }
        List<ProcessRuntimeGateway.CcNode> nodes = runtimeGateway.ccNodes(instance.getFlowableDefId());
        if (CollectionUtils.isEmpty(nodes)) {
            return;
        }
        Set<String> finishedActivityIds = runtimeGateway.finishedActivityIds(instance.getFlowableProcessInstanceId());
        List<ProcessRuntimeGateway.CcNode> reached = nodes.stream()
                .filter(node -> finishedActivityIds.contains(node.nodeId()))
                .toList();
        if (reached.isEmpty()) {
            return;
        }

        // 已落库的 (节点, 抄送人) 组合，避免重复插入
        Set<String> recorded = instanceCcMapper.selectList(Wrappers.<InstanceCc>lambdaQuery()
                        .eq(InstanceCc::getInstanceId, instance.getId())
                        .select(InstanceCc::getNodeId, InstanceCc::getCcPersonId))
                .stream()
                .map(record -> key(record.getNodeId(), record.getCcPersonId()))
                .collect(Collectors.toCollection(HashSet::new));

        WebOperator op = operator == null ? WebOperator.SYS : operator;
        int inserted = 0;
        for (ProcessRuntimeGateway.CcNode node : reached) {
            for (Long ccPersonId : parsePersonIds(node.ccUsers())) {
                if (!recorded.add(key(node.nodeId(), ccPersonId))) {
                    continue;
                }
                try {
                    InstanceCcService.UpsertDTO upserted = instanceCcService.upsert(
                            InstanceCcService.UpsertReq.builder()
                                    .cc(InstanceCc.builder()
                                            .instanceId(instance.getId())
                                            .nodeId(node.nodeId())
                                            .nodeName(StringUtils.defaultString(node.nodeName()))
                                            .ccPersonId(ccPersonId)
                                            .build())
                                    .operator(op)
                                    .build());
                    if (upserted.isChanged()) {
                        inserted++;
                    }
                } catch (Exception e) {
                    // 单条抄送失败不影响其余抄送与审批推进，下一轮同步会幂等补齐
                    log.warn("抄送记录写入失败：instanceId={}, node={}, ccPersonId={}",
                            instance.getId(), node.nodeId(), ccPersonId, e);
                }
            }
        }
        if (inserted > 0) {
            log.info("抄送记录已生成：instanceId={}, count={}", instance.getId(), inserted);
        }
    }

    /** 幂等键：节点 + 抄送人 */
    private String key(String nodeId, Long ccPersonId) {
        return StringUtils.defaultString(nodeId) + ":" + ccPersonId;
    }

    /** 抄送人串 → 人员ID列表（非数字跳过，按公共约定不做抄送） */
    private List<Long> parsePersonIds(String raw) {
        String[] parts = StringUtils.split(StringUtils.defaultString(raw), USER_ID_DELIMITER);
        if (parts == null) {
            return List.of();
        }
        return Arrays.stream(parts)
                .map(StringUtils::trimToNull)
                .filter(Objects::nonNull)
                .map(this::parsePersonId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }

    private Long parsePersonId(String value) {
        try {
            return Long.valueOf(value);
        } catch (NumberFormatException e) {
            log.warn("抄送人[{}]无法解析为人员ID，已忽略", value);
            return null;
        }
    }
}
