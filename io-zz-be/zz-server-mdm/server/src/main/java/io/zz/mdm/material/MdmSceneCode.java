package io.zz.mdm.material;

/**
 * 发号器场景编码：编码由 infra 发号器生成，调用前需在 infra 端按同名场景配置模板与归属服务。
 * <p>
 * 参考模板：{@code MD${date}${seq:6}}（MATERIAL）、{@code MDC${seq:6}}（分类）、{@code MDU${seq:6}}（单位）、
 * {@code MDA${seq:6}}（扩展属性）；owner 建议填 {@code mdm-server}。
 */
public interface MdmSceneCode {

    /** 物料编码。 */
    String MATERIAL = "MD_MATERIAL";

    /** 物料分类编码。 */
    String MATERIAL_CATEGORY = "MD_MATERIAL_CATEGORY";

    /** 计量单位编码。 */
    String UNIT = "MD_UNIT";

    /** 扩展属性定义编码。 */
    String MATERIAL_ATTR = "MD_MATERIAL_ATTR";
}
