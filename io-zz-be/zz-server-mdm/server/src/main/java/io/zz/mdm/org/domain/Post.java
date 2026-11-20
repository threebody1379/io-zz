package io.zz.mdm.org.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * 岗位主数据。租户隔离，status 启停，不物理删除。
 * <p>
 * code 租户内唯一且创建后不可变，由调用方显式传入（本域不依赖 infra 发号器配置）。
 * 分类走 foundation 通用树形字典 md_category（type = POST），岗位本身保持扁平。
 * 与 iam 的岗位（iam_post）暂时独立：不复用其类或表，挂接组织通过 md_org_post 关联。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "md_post", autoResultMap = true)
public class Post extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 岗位编码：租户内唯一，创建后不可变 */
    private String code;

    /** 岗位名称 */
    private String name;

    /** 岗位分类 md_category.id（type = POST）；NULL 表示未分类 */
    private Long categoryId;

    /** 显示顺序（升序） */
    private Integer priority;

    /** 状态：ENABLE / DISABLE */
    private EnableEnum status;
}
