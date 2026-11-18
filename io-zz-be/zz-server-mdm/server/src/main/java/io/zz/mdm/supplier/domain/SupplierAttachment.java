package io.zz.mdm.supplier.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * 供应商附件：从属供应商，无 tenant_id，靠 supplier_id 间接隔离，随主表 upsert 全量维护，可物理删除。
 * 字段与文件格式口径同 MaterialAttachment。
 * feature 位首期无登记位。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "md_supplier_attachment", autoResultMap = true)
public class SupplierAttachment extends UpsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long supplierId;

    /** 附件名称 */
    private String name;

    /** 文件格式，未指定默认 IMAGE；由 web-options 下发 */
    private FileType fileType;

    /** 访问地址（OSS 等） */
    private String url;

    /** 显示顺序（升序） */
    private Integer priority;

    /** 文件格式：由 web-options 下发，前端只做展示映射，不作为唯一真源。 */
    @Getter
    @AllArgsConstructor
    public enum FileType {
        IMAGE("图片"),
        VIDEO("视频"),
        DOC("文档"),
        OTHER("其它"),
        ;

        private final String desc;
    }
}
