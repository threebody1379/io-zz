package io.zz.ticket.ticket.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.WebOption;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.List;

/**
 * 工单类型配置（需租户隔离）。
 * <p>
 * 类型用于维护比 {@link TicketCategory} 更细的业务类型，并绑定分类、默认处理组、
 * 默认优先级、默认分配策略及审批流程模板编码。创建工单时把类型名称快照到主表；
 * 提交审批时按类型绑定的流程编码解析当前环境的 templateId。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "ticket_type", autoResultMap = true)
public class TicketType extends UpsertTenantEntity {

    public static final String DISPATCH_MANUAL = "MANUAL";
    public static final String DISPATCH_LEAST_LOAD = "LEAST_LOAD";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 类型编码（租户内唯一，创建后不建议修改） */
    private String code;

    /** 类型名称 */
    private String name;

    /** 类型说明 */
    private String description;

    /** 归属分类ID（ticket_category.id） */
    private Long categoryId;

    /** 绑定的 flow 流程模板编码（租户内唯一） */
    private String flowTemplateCode;

    /** 默认优先级 */
    private Ticket.Priority defaultPriority;

    /** 默认处理工作组ID（flow_work_group.id） */
    private Long defaultWorkGroupId;

    /** 默认处理工作组名称快照 */
    private String defaultWorkGroupName;

    /** 默认分配策略：MANUAL / LEAST_LOAD */
    private String defaultDispatchStrategy;

    /** 展示顺序（升序） */
    private Integer sort;

    /** 状态：ENABLE / DISABLE */
    private EnableEnum status;

    /** 默认分配策略字典 */
    public static List<WebOption> dispatchStrategyOptions() {
        return List.of(
                WebOption.builder().code(DISPATCH_MANUAL).name("人工认领").build(),
                WebOption.builder().code(DISPATCH_LEAST_LOAD).name("自动分配（最少工单优先）").build());
    }
}
