package com.autodeal.ShreeGaneshAutodeal.dto;


import com.fasterxml.jackson.annotation.JsonAnyGetter;

public class SalePriceUpdateRequest {
    private Integer salePrice;


    public void setSalePrice(Integer salePrice){
        this.salePrice = salePrice;
    }

    //getter fr tis
    public Integer getSalePrice(){
        return this.salePrice;
    }

}
