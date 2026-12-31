package io.zz.flow.api;

import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 流程实例（申请单）跨服务契约：供 ticket-server 等调用方发起 / 撤销 / 查询流程实例。
 * <p>
 * 路径与 flow-server {@code InstanceController} 对齐：{@code lb://flow-server/instance} + {@code /start} 等。
 * 仅声明调用方关心的字段，服务端返回的其它字段在反序列化时忽略（与 {@code MdmOrgApi} 同口径）。
 * 枚举（实例状态 / 任务状态 / 办理动作）一律按字符串接收，避免契约耦合 flow 内部枚举。
 */
@HttpExchange("lb://flow-server/instance")
public interface FlowInstanceApi {

    /** 发起流程：启动 Flowable 实例并生成首个节点待办 */
    @PostExchange("/start")
    StartResponse start(@RequestBody StartReq req);

    /** 撤销流程：仅发起人本人、审批中可撤销 */
    @PostExchange("/cancel")
    CancelResponse cancel(@RequestBody CancelReq req);

    /** 流程实例详情：needTasks=true 时装配审批任务流水 */
    @PostExchange("/detail")
    InstanceResult detail(@RequestBody DetailReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class StartReq {
        /** 流程模板ID（必须已启用且已发布） */
        Long templateId;
        /** 申请标题 */
        String title;
        /** 表单数据（同步作为流程变量） */
        Map<String, Object> formData;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class CancelReq {
        /** 流程实例ID */
        Long id;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class DetailReq {
        /** 流程实例ID */
        Long id;
        /** 是否装配审批任务流水 */
        Boolean needTasks;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class StartResponse {
        InstanceResult instance;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class CancelResponse {
        InstanceResult instance;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class InstanceResult {
        Long id;
        String code;
        String title;
        Long templateId;
        String templateCode;
        String templateName;
        String flowableProcessInstanceId;
        String flowableDefId;
        /** 实例状态：RUNNING / APPROVED / REJECTED / CANCELLED（字符串，避免耦合 flow 枚举） */
        String status;
        LocalDateTime startTime;
        LocalDateTime endTime;
        Long applicantPersonId;
        String applicantPersonName;
        Long orgId;
        String orgName;
        Map<String, Object> formData;
        /** 审批任务流水（needTasks=true 时装配） */
        List<TaskResult> tasks;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class TaskResult {
        Long id;
        Long instanceId;
        /** 流程节点名称 */
        String nodeName;
        /** 审批人ID（公共待办为空） */
        Long assigneePersonId;
        /** 审批人姓名（办理时回填） */
        String assigneePersonName;
        /** 任务状态：PENDING 待审批 / DONE 已办理 / CANCELLED 已取消 */
        String status;
        /** 办理动作：APPROVED 同意 / REJECTED 驳回 */
        String action;
        /** 审批意见 */
        String comment;
        LocalDateTime dealTime;
        LocalDateTime createTime;
    }
}
