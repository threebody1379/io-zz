package io.zz.infra.mcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.InsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;

/**
 * 公告阅读记录：一个用户对一条公告只记一条（uk_announce_view_log），已读上报幂等。
 * 只写不改，故继承 {@link InsertTenantEntity}，不需要 modifier 四件套。
 * 与公告一样不带 orgId，避免被 org 数据权限插件接管。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "announce_view_log", autoResultMap = true)
public class AnnounceViewLog extends InsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属公告（announce.id）
     */
    private Long announceId;

    /**
     * 阅读人账户ID
     */
    private Long accountId;

    /**
     * 首次阅读时间
     */
    private LocalDateTime viewTime;
}
