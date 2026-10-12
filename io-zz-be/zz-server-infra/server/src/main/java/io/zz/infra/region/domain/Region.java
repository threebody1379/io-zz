package io.zz.infra.region.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Set;

@Data
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
@TableName(value = "region", autoResultMap = true)
public class Region {
    /**
     * 主键ID
     */
    @TableId(type = IdType.INPUT)
    private Long id;

    private String code;

    /**
     * 名称
     */
    private String name;

    /**
     * 父级ID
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
