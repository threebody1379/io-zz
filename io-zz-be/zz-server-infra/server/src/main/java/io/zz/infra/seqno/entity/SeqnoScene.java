package io.zz.infra.seqno.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertEntity;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.List;

/**
 * 发号器场景定义：每个业务场景的编码生成规则。
 * 全局共享配置（无 tenant_id），供其它服务按 {@code code} 取号。
 * 编码由 {@code pattern} 模板渲染（见 io.zz.infra.seqno.codec）；模板为空时走兼容模式
 * 「前缀 + 日期(可选) + 左补零流水号」。流水按「周期键」重置，周期不得细于编码中的日期精度。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "seqno_scene", autoResultMap = true)
public class SeqnoScene extends UpsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 场景编码（全局唯一，其它服务按此取号）
     */
    private String code;

    /**
     * 场景名称
     */
    private String name;

    /**
     * 归属服务名数组（后端服务名，来自注册中心服务列表；JSON 数组列）
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private List<String> owner;

    /**
     * 编码前缀
     */
    private String prefix;

    /**
     * 编码模板，支持 ${date:...} / ${seq:...} / ${param:...} / ${code} / ${prefix} / ${check} / ${random}；
     * 为空则走兼容模式（prefix + datePattern + 左补零流水）
     */
    private String pattern;

    /**
     * 日期格式（Java DateTimeFormatter 模式，如 yyyyMMdd）；为空则不拼接日期
     */
    private String datePattern;

    /**
     * 流水号位数（不足左侧补零）
     */
    private Integer seqLength;

    /**
     * 流水起始值
     */
    private Long seqStart;

    /**
     * 步长（每次递增）
     */
    private Integer step;

    /**
     * 重置周期
     */
    private ResetType resetType;

    /**
     * 当前流水值（下一次发号取值）
     */
    private Long currentValue;

    /**
     * 最近一次发号的周期键（yyyy / yyyyMM / yyyyMMdd / ...，由模板日期精度与 resetType 共同决定），用于重置判定
     */
    private String lastIssueDate;

    /**
     * 启用状态
     */
    private EnableEnum status;

    /**
     * 备注
     */
    private String remark;

    @Getter
    @AllArgsConstructor
    public enum ResetType {
        NONE("不重置"),
        DAILY("按日重置"),
        MONTHLY("按月重置"),
        YEARLY("按年重置"),
        ;

        private final String desc;
    }
}
