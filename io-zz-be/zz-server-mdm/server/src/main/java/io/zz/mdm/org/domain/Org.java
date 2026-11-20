package io.zz.mdm.org.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * 组织主数据（公司 / 部门）。租户隔离，status 启停，不物理删除。
 * <p>
 * code 租户内唯一且创建后不可变，由调用方显式传入（本域不依赖 infra 发号器配置）。
 * org_type 区分 COMPANY 公司 / DEPARTMENT 部门，未指定默认 DEPARTMENT。
 * parent_id + id_path 维护层级，id_path 为分号包裹、含自身的祖先链（如 ;1;2;），由服务层维护。
 * leader_id 只保存用户 ID，不在本域装配 iam 的用户对象；与 iam.org 暂时独立。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "md_org", autoResultMap = true)
public class Org extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 组织编码：租户内唯一，创建后不可变 */
    private String code;

    /** 组织名称 */
    private String name;

    /** 组织类型，未指定默认 DEPARTMENT；由 web-options 下发 */
    private OrgType orgType;

    /** 上级组织 ID（md_org.id）；根节点的 parent_id 为 NULL */
    private Long parentId;

    /** 祖先 id 链（分号包裹、含自身，如 ;1;2;），由服务层维护 */
    private String idPath;

    /** 显示顺序（升序） */
    private Integer priority;

    /** 联系电话 */
    private String mobile;

    /** 邮箱 */
    private String email;

    /** 地址（纯文本，不关联 md_region） */
    private String address;

    /** 组织主管用户 ID（仅存 ID，本域不装配用户信息） */
    private Long leaderId;

    /** 状态：ENABLE / DISABLE */
    private EnableEnum status;

    /** 组织类型：由 web-options 下发，前端只做展示映射，不作为唯一真源。 */
    @Getter
    @AllArgsConstructor
    public enum OrgType {
        COMPANY("公司"),
        DEPARTMENT("部门"),
        ;

        private final String desc;
    }
}
