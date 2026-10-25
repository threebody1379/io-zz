package io.zz.ecs.goods.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.ecs.goods.entity.Attachment;
import org.apache.ibatis.annotations.Mapper;

/**
 * 商品附件（通用）Mapper。
 */
@Mapper
public interface AttachmentMapper extends BaseMapper<Attachment> {
}
