package io.zz.support.dao.entity;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@NoArgsConstructor
@SuperBuilder(toBuilder = true)
public class UpsertTenantEntity extends InsertTenantEntity {

    /**
     * 更新者ID
     */
    private Long modifierId;

    /**
     * 更新者姓名
     */
    private String modifier;

    /**
     * 更新时间，由数据库 ON UPDATE 填充（建表语句 ON UPDATE CURRENT_TIMESTAMP），MyBatis-Plus 不自动填充
     */
    private LocalDateTime modifyTime;
}
