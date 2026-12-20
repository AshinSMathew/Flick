package com.anonymous.scrollmeter

import android.content.Context
import androidx.work.WorkerParameters

// WorkManager persists class names. Previously scheduled uploads must still run.
class CircleWorker(context: Context, params: WorkerParameters) :
    `in`.ashinsabu.flick.CircleWorker(context, params)

class WinnerWorker(context: Context, params: WorkerParameters) :
    `in`.ashinsabu.flick.WinnerWorker(context, params)
