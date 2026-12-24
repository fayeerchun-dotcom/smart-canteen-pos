package com.canteen.pos.domain;

import com.canteen.pos.common.BizException;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 内存菜品目录，按 ID 与前缀查询。
 * 本质是个 Map，但对外提供带校验的查询方法，避免各处自己判空（设计文档 4.5 节）。
 */
public class ProductCatalog {

    private final Map<String, ProductDescription> byId = new HashMap<>();

    /** 启动时一次性载入，重复 ID 说明数据有问题，直接失败 */
    public void load(Collection<ProductDescription> list) {
        byId.clear();
        for (ProductDescription p : list) {
            if (byId.put(p.getProductId(), p) != null) {
                throw new BizException("菜品目录存在重复 ID：" + p.getProductId());
            }
        }
    }

    /** 不存在或已下架抛业务异常，消息可直接给界面 */
    public ProductDescription get(String productId) {
        ProductDescription p = byId.get(productId == null ? "" : productId.toUpperCase());
        if (p == null) {
            throw new BizException("菜品不存在：" + productId);
        }
        if (!p.isOnSale()) {
            throw new BizException("菜品已下架：" + p.getName());
        }
        return p;
    }

    /** 收银员只输入前缀时列出候选，对应 NFR-U-02 */
    public List<ProductDescription> findByPrefix(String prefix) {
        List<ProductDescription> result = new ArrayList<>();
        String key = prefix == null ? "" : prefix.toUpperCase();
        for (ProductDescription p : byId.values()) {
            if (p.getProductId().startsWith(key) && p.isOnSale()) {
                result.add(p);
            }
        }
        result.sort((a, b) -> a.getProductId().compareTo(b.getProductId()));
        return result;
    }

    public int size() {
        return byId.size();
    }
}
