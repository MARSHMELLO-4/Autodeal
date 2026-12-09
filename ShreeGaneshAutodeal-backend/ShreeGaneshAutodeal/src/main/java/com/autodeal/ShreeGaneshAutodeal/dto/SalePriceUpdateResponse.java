package com.autodeal.ShreeGaneshAutodeal.dto;


public class SalePriceUpdateResponse {

    private String message;

    public SalePriceUpdateResponse(String message){
        this.message = message;
    }

    public String getMessage() {
        return this.message;
    }


    public void setMessage(String message) {
        this.message = message;
    }

}
