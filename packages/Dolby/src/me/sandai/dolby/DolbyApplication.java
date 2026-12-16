/*
 * Copyright (C) 2026 YorokobiMaster
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package me.sandai.dolby;

import android.app.Application;

public class DolbyApplication extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        if (android.os.UserHandle.myUserId() != android.os.UserHandle.USER_SYSTEM) return;
        DolbyController.getInstance(this).init();
    }
}
