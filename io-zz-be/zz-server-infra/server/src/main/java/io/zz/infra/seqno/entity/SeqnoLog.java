package io.zz.infra.seqno.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.InsertEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * 发号器流水：每次成功发号追加一条记录，作为发号流水与溯源依据（append-only）。
 * 无 tenant_id（流水不隔离），可见性由场景 code 间接决定。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "seqno_log", autoResultMap = true)
public class SeqnoLog extends InsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 场景ID（关联 seqno_scene.id）
     */
    private Long sceneId;

    /**
     * 发号时的周期键（yyyy / yyyyMM / yyyyMMdd / ...；无周期时为 yyyyMMdd）
     */
    private String bizDate;

    /**
     * 本次流水值
     */
    private Long seqValue;

    /**
     * 生成的完整编码
     */
    private String generatedCode;
}
