package io.zz.support.dao.support.wrapper;

/**
 * 仅包内可访问
 *
 */
@FunctionalInterface
public interface TriConsumer<K, V, S> {
    /**
     * 三入参的consumer
     *
     * @param k
     * @param v
     * @param s
     */
    void accept(K k, V v, S s);
}
