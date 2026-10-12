package io.zz.agent.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.mask.MaskType;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.mybatisplus.plugins.encrypt.EncryptField;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * 大模型凭证（阿里云百炼、DeepSeek、OpenAI、本地 Ollama 等）。
 * <p>
 * 一个凭证可配一个 API Key（{@code apiKey}），并挂载 N 个模型（{@link Model}）。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "model_credential", autoResultMap = true)
public class ModelCredential extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 凭证编码，租户内唯一
     */
    private String code;

    /**
     * 凭证名称
     */
    private String name;

    /**
     * 所属厂商 model_vendor.id
     */
    private Long vendorId;

    /**
     * 备注（原名 desc 是 SQL 保留字，列名用 remark）
     */
    private String remark;

    /**
     * 状态：ENABLE / DISABLE
     */
    private EnableEnum status;

    /**
     * API Key（加密存储：写库自动加密、查询自动解密，仅支持 = / IN 等值检索；
     * 对外输出按 MaskType.GENERAL 打码，detail / upsert 场景才返回明文）。
     */
    @EncryptField(maskType = MaskType.GENERAL)
    private String apiKey;

}
