package io.zz.mdm.foundation.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * MDM 通用附件：从属主档的子表，无 tenant_id，靠 ref_type + ref_id 隔离，可物理删除。
 * 物料 / SKU / 供应商附件合并至此，ref_type 区分归属对象类型。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "md_attachment", autoResultMap = true)
public class Attachment extends UpsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 归属对象类型：MATERIAL / SKU / SUPPLIER */
    private RefType refType;

    /** 归属对象ID（material_id / sku_id / supplier_id） */
    private Long refId;

    /** 附件名称 */
    private String name;

    /** 文件格式：未指定默认 IMAGE；由 web-options 下发 */
    private FileTypeEnum fileType;

    /** 访问地址（OSS 等） */
    private String url;

    /** 显示顺序（升序） */
    private Integer priority;

    /** 文件格式：由 web-options 下发，前端只做展示映射，不作为唯一真源。 */
    @Getter
    @AllArgsConstructor
    public enum FileTypeEnum {
        IMAGE("图片"),
        VIDEO("视频"),
        DOC("文档"),
        OTHER("其它"),
        ;

        private final String desc;
    }
}
