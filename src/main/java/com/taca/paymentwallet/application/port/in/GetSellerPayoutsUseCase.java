package com.taca.paymentwallet.application.port.in;

import com.taca.paymentwallet.application.query.GetSellerPayoutsQuery;
import com.taca.paymentwallet.application.result.GetSellerPayoutsResult;

public interface GetSellerPayoutsUseCase {

    GetSellerPayoutsResult execute(GetSellerPayoutsQuery query);
}
