package io.zz.sns.im.entity.content;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/** 视频消息内容：时长为秒，宽高可选 */
@Data
@EqualsAndHashCode(callSuper = true)
@NoArgsConstructor
@AllArgsConstructor
public class VideoContent extends FileContent {

    /** 视频时长（秒），必须大于 0 */
    private Integer duration;
    /** 视频宽度，大于 0 时校验 */
    private Integer width;
    /** 视频高度，大于 0 时校验 */
    private Integer height;

    @Override
    public void check() {
        super.check();
        Zssert.isTrue(duration != null && duration > 0,
                ResultCode.INVALID_PARAMS, "视频消息缺少时长");
        checkSize(width, "视频宽度");
        checkSize(height, "视频高度");
    }

    private void checkSize(Integer value, String label) {
        if (value == null) {
            return;
        }
        Zssert.isTrue(value > 0, ResultCode.INVALID_PARAMS, label + "必须大于 0");
    }
}
