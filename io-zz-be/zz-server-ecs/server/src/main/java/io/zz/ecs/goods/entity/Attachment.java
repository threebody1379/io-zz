package io.zz.ecs.goods.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * 商品附件实体。
 * <p>
 * 上传的图片 / 视频等文件，直接归属某个对象：ref_type 标识归属对象类型（SPU / SKU / CATEGORY），
 * ref_id 为对象主键；file_type 区分文件类型（IMAGE 图片 / VIDEO 视频），url 为访问地址。
 * 不单独建关联表，附件即引用。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "goods_attachment", autoResultMap = true)
public class Attachment extends UpsertEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 附件名称（便于展示/检索） */
    private String name;

    /** 归属对象类型：SPU / SKU / CATEGORY */
    private RefTypeEnum refType;

    /** 归属对象ID（spu_id / sku_id / category_id） */
    private Long refId;

    /** 文件类型：IMAGE 图片 / VIDEO 视频 */
    private FileTypeEnum fileType;

    /** 访问地址（OSS 等） */
    private String url;

    /** 显示顺序（升序） */
    private Integer priority;

    /** 状态：ENABLE / DISABLE */
    private EnableEnum status;

    /**
     * 文件类型枚举（与数据库 file_type 列值一致，存枚举名）。
     */
    @Getter
    @AllArgsConstructor
    public enum FileTypeEnum {
        IMAGE("图片"),
        VIDEO("视频");

        private final String desc;
    }
}
