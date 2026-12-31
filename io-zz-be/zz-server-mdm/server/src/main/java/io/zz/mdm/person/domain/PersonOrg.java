package io.zz.mdm.person.domain;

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
 * 人员-组织关联：一个人员可属于多个组织，一个组织下也可有多个人。
 * <p>
 * 纯关联表，不建 tenant_id，靠 person_id 间接隔离；物理删除，不设 status。
 * 随人员 upsert 全量覆盖（null 不改、空列表清空、有值全量覆盖）。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "md_person_org", autoResultMap = true)
public class PersonOrg extends UpsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 人员 ID（md_person.id） */
    private Long personId;

    /** 组织 ID（md_org.id） */
    private Long orgId;

    /** 显示顺序（升序） */
    private Integer priority;
}
