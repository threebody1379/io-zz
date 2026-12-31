package io.zz.mdm.org.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * 组织-岗位关联：一个组织下可设置多个岗位，一个岗位也可挂到多个组织。
 * <p>
 * 纯关联表，不建 tenant_id，靠 org_id / post_id 间接隔离；物理删除，不设 status。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "md_org_post", autoResultMap = true)
public class OrgPost extends UpsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 组织 ID（md_org.id） */
    private Long orgId;

    /** 岗位 ID（md_post.id） */
    private Long postId;

    /** 显示顺序（升序） */
    private Integer priority;
}
