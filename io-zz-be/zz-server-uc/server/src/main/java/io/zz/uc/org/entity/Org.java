package io.zz.uc.org.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.support.mysql.MybatisPlusConverterUtils;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * 组织部门表
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "uc_org", autoResultMap = true)
public class Org extends UpsertTenantEntity {

    /**
     * 部门ID
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 部门编码
     */
    private String code;

    /**
     * 部门名称
     */
    private String name;
    /**
     * 上级部门
     */
    private Long parentId;
    /**
     * id路径 分号: 分割
     */
    private String idPath;

    /**
     * 显示顺序
     */
    private Integer priority;

    /**
     * 联系电话
     */
    private String mobile;
    /**
     * 邮箱
     */
    private String email;
    /**
     * 地址
     */
    private String address;

    /**
     * 部门主管用户ID（流程审批人规则「部门主管」解析依据）
     */
    private Long leaderId;

    /**
     * 状态：ENABLE / DISABLE
     */
    private EnableEnum status;

    /**
     * 属性名 → 列名（仅允许本实体字段，避免任意列名拼接入 SQL）
     */
    public static String columnOf(String property) {
        String column = MybatisPlusConverterUtils.getFieldMapping(Org.class).get(property);
        Zssert.checkNonNull(column, "不支持置空的字段[" + property + "]");
        return column;
    }
}
