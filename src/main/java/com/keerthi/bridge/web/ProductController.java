package com.keerthi.bridge.web;

import com.keerthi.bridge.client.InventoryClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/products")
public class ProductController {

    private final InventoryClient inventory;

    public ProductController(InventoryClient inventory) {
        this.inventory = inventory;
    }

    @GetMapping("/{sku}")
    public ProductResponse get(@PathVariable String sku) {
        return ProductResponse.from(inventory.getProduct(sku));
    }
}
