package io.zz.sns.im.entity.content;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/** 图片消息内容 */
@Data
@EqualsAndHashCode(callSuper = true)
@NoArgsConstructor
@AllArgsConstructor
public class ImageContent extends FileContent {

    /** 图片宽度，大于 0 时校验 */
    private Integer width;
    /** 图片高度，大于 0 时校验 */
    private Integer height;

    @Override
    public void check() {
        super.check();
        checkSize(width, "图片宽度");
        checkSize(height, "图片高度");
    }

    private void checkSize(Integer value, String label) {
        if (value == null) {
            return;
        }
        Zssert.isTrue(value > 0, ResultCode.INVALID_PARAMS, label + "必须大于 0");
    }
}
