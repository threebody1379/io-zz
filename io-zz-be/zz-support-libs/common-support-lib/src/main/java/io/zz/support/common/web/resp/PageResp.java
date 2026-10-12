package io.zz.support.common.web.resp;

import com.google.common.collect.ImmutableList;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Optional;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PageResp<T> {
    /**
     * 总数
     */
    private long total = 0;
    private long size = 10;
    private long current = 1;
    private List<T> data;

    public List<T> getData() {
        return Optional.ofNullable(data).orElse(ImmutableList.of());
    }

    public boolean hasNext() {
        return this.current < this.getPages();
    }

    public long getPages() {
        if (this.getSize() == 0L) {
            return 0L;
        }


        long pages = this.getTotal() / this.getSize();
        if (this.getTotal() % this.getSize() != 0L) {
            ++pages;
        }
        return pages;
    }
}
