package io.zz.mdm.material.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * 物料附件：从属物料的子表，无 tenant_id，靠 material_id 隔离，可物理删除。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "md_material_attachment", autoResultMap = true)
public class MaterialAttachment extends UpsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long materialId;

    private String name;

    private FileTypeEnum fileType;

    private String url;

    private Integer priority;

    /** 物料附件文件类型。 */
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
