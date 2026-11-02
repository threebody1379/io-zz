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
 * 商户附件：门店图片、证照等文件，直接归属商户（{@link #merchantId}）。
 * <p>
 * 一个商户可挂多条（门头图 / 门店环境 / 营业执照 / 许可证），
 * {@link #usageType} 区分用途，{@link #priority} 控制展示顺序；
 * 门店主图仍在 {@code merchant.logo}，本表存多图与证照，不单独建关联表。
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

    /** 归属商户 / 门店ID（merchant.id） */
    private Long merchantId;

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
