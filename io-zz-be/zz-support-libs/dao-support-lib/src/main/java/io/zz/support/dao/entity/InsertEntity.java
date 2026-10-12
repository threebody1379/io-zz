package io.zz.support.dao.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;
import java.util.Map;

@Data
@NoArgsConstructor
@SuperBuilder(toBuilder = true)
public class InsertEntity {

    /**
     * 特性标识，使用bit位标识不同特性
     */
    private Long feature;

    /**
     * 额外信息，存储JSON格式扩展数据。
     * <p>
     */
    @TableField(typeHandler = Jackson3TypeHandler.class, fill = FieldFill.INSERT_UPDATE)
    private Map<String, Object> ext;

    /**
     * 创建者ID
     */
    private Long creatorId;

    /**
     * 创建者姓名
     */
    private String creator;

    /**
     * 创建时间，由数据库默认值填充（建表语句 DEFAULT CURRENT_TIMESTAMP），MyBatis-Plus 不自动填充
     */
    private LocalDateTime createTime;
}
