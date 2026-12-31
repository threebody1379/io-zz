package io.zz.member.category.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * 会员分类（树形）：会员主档通过 category_id 归属分类，租户隔离。
 * <p>
 * code 租户内唯一，缺省由后端生成；parent_id 指向同租户上级，根节点为 NULL 且创建后不可修改；
 * id_path 为分号包裹且含自身的祖先链（如 ;1;5;），由服务层维护。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "member_category", autoResultMap = true)
public class MemberCategory extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 分类编码：租户内唯一，未传时由后端生成，创建后不可修改 */
    private String code;

    /** 分类名称 */
    private String name;

    /** 上级分类ID，根节点为 NULL；创建后不可修改 */
    private Long parentId;

    /** 祖先 id 链（分号包裹、含自身），如 ;1;5;；由服务层维护 */
    private String idPath;

    /** 显示顺序（升序） */
    private Integer priority;

    private EnableEnum status;
}
