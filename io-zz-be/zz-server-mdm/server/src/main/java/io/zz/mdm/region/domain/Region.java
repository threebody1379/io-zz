package io.zz.mdm.region.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Set;

/**
 * 行政区划主档。按租户隔离：code 在租户内唯一（uk(tenant_id, code)），
 * 省/市/区县由租户初始化导入，镇/街道允许租户自行添加。
 */
@Data
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "md_region", autoResultMap = true)
public class Region extends UpsertTenantEntity {

    /**
     * 主键ID（库内代理键，不再等于行政区划代码）
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 行政区划编码，租户内唯一
     */
    private String code;

    /**
     * 名称
     */
    private String name;

    /**
     * 父级ID（同一租户内的父节点 id；0 表示根节点）
     */
    private Long parentId;

    /**
     * 层级，国家从0开始
     */
    private Short level;

    /**
     * 经度（东经为正，西经为负），范围 [-180, 180]
     */
    private BigDecimal lng;

    /**
     * 纬度（北纬为正，南纬为负），范围 [-90, 90]
     */
    private BigDecimal lat;

    /**
     * geohash：新增/更新时由 lng/lat 自动计算，不需要外部传入
     */
    private String geoHash;

    private EnableEnum status;

    @Getter
    @AllArgsConstructor
    public enum RegionTypeEnum {
        UNKNOWN(-1, Set.of()),
        COUNTRY(0, Set.of()),
        PROVINCE(1, Set.of("省", "自治区", "市", "特别行政区")),
        CITY(2, Set.of("市", "地区", "自治州", "盟")),
        COUNTY(3, Set.of("区", "县", "自治县", "市", "旗", "自治旗", "特区", "林区")),
        TOWN(4, Set.of("乡", "镇", "街道", "民族乡", "苏木", "民族苏木"));

        private final int level;
        private final Set<String> suffixes;

        public static RegionTypeEnum valueOf(Short level) {
            if (level == null) {
                return UNKNOWN;
            }

            return Arrays.stream(values())
                    .filter(t -> t.getLevel() == level.intValue())
                    .findFirst()
                    .orElse(UNKNOWN);
        }
    }
}
