package io.zz.mdm.store.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.mdm.store.domain.config.IStoreConfig;
import io.zz.mdm.store.domain.config.OfflineStoreConfig;
import io.zz.mdm.store.domain.config.OnlineStoreConfig;
import io.zz.mdm.store.domain.config.VirtualStoreConfig;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.mask.MaskType;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.mybatisplus.plugins.encrypt.EncryptField;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.Map;

/**
 * 店铺主数据（租户内统一身份）。租户隔离，status 启停，不物理删除。
 * <p>
 * code 租户内唯一且创建后不可变；phone 加密存储，空串由服务层规范化为 NULL 后落库。
 * config 为按 storeType 区分的参数 JSON：线下收银终端号 / 省市区，线上平台类型，虚拟暂无参数。
 * version 为聚合乐观锁，主表与联系人 / 地址 / 附件变更都会推进。
 * ECS 已移除 merchant / merchantStore；store_id 就是 md_store.id（线下门店为 OFFLINE），不作为身份或隔离维度。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "md_store", autoResultMap = true)
public class Store extends UpsertTenantEntity {

    /** infra 发号器场景码：code 未传时使用 */
    public static final String SEQNO_SCENE = "MD_STORE";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 店铺编码：租户内唯一，创建后不可变（未传时由 infra 发号器按场景 {@link #SEQNO_SCENE} 生成） */
    private String code;

    /** 店铺名称 */
    private String name;

    /** 店铺简称 */
    private String shortName;

    /** 店铺类型，未指定默认 OFFLINE；创建后不可修改，由 web-options 下发 */
    private StoreType storeType;

    /** 店铺分类 md_category.id（type = STORE）；NULL 表示未分类 */
    private Long categoryId;

    /** 联系电话：加密存储，确定性密文支持等值检索，不纳入 keyword */
    @EncryptField(maskType = MaskType.MOBILE)
    private String phone;

    /** 店铺地址（纯文本，不关联 md_region；结构化地址在地址子表维护） */
    private String address;

    /** 备注 */
    private String remark;

    /**
     * 店铺参数：结构由 {@link StoreType#getConfigClass()} 决定，入库前按类型校验。
     * OFFLINE = 收银终端号 + 省市区；ONLINE = 平台类型；VIRTUAL 可为空。
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> config;

    private EnableEnum status;

    /** 聚合乐观锁版本号：更新（含仅改子表）必须回传列表/详情拿到的值 */
    private Integer version;

    /** 按店铺类型把 config JSON 解析成对应参数对象；config / storeType 为空时返回 null。 */
    public IStoreConfig typedConfig() {
        if (config == null || storeType == null) {
            return null;
        }
        return JsonUtil.convert(config, storeType.getConfigClass());
    }

    /** 店铺类型：configClass 决定 config 结构，web-options 下发字段元数据供前端动态渲染。 */
    @Getter
    @AllArgsConstructor
    public enum StoreType {
        ONLINE("线上", OnlineStoreConfig.class),
        OFFLINE("线下", OfflineStoreConfig.class),
        VIRTUAL("虚拟", VirtualStoreConfig.class),
        ;

        private final String desc;
        /** 该类型对应的参数类，用于 config 反序列化 / 校验 / 字段元数据生成 */
        private final Class<? extends IStoreConfig> configClass;
    }
}
