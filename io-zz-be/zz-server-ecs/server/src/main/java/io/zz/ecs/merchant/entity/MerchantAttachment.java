package io.zz.ecs.merchant.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * 商户 / 门店附件：统一落在 {@code merchant_attachment}，以 {@link #refType} + {@link #refId}
 * 标识归属（证照等主体资料归商户 MERCHANT，门头图 / 门店环境等经营资料归门店 STORE），
 * 不单独建关联表；{@link #usageType} 区分用途，{@link #priority} 控制展示顺序。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "merchant_attachment", autoResultMap = true)
public class MerchantAttachment extends UpsertEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 归属对象类型，见 {@link RefType} */
    private RefType refType;

    /** 归属对象ID（merchant.id / merchant_store.id） */
    private Long refId;

    /** 附件名称（便于展示 / 检索） */
    private String name;

    /** 附件用途，见 {@link UsageType} */
    private UsageType usageType;

    /** 文件类型，见 {@link FileType} */
    private FileType fileType;

    /** 访问地址（OSS 等） */
    private String url;

    /** 显示顺序（升序） */
    private Integer priority;

    /** 状态：ENABLE / DISABLE */
    private EnableEnum status;

    /**
     * 归属对象类型（与数据库 {@code ref_type} 列值一致，存枚举名）。
     */
    @Getter
    @AllArgsConstructor
    public enum RefType {
        MERCHANT("商户"),
        STORE("门店"),
        ;
        private final String desc;
    }

    /**
     * 附件用途。
     */
    @Getter
    @AllArgsConstructor
    public enum UsageType {
        LOGO("Logo/门头图"),
        ENVIRONMENT("门店环境"),
        LICENSE("营业执照"),
        PERMIT("经营许可证"),
        OTHER("其它"),
        ;
        private final String desc;
    }

    /**
     * 文件类型。
     */
    @Getter
    @AllArgsConstructor
    public enum FileType {
        IMAGE("图片"),
        VIDEO("视频"),
        ;
        private final String desc;
    }
}
