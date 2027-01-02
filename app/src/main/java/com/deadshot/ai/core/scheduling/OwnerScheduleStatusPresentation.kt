package com.deadshot.ai.core.scheduling

/**
 * Owner-facing explanation of durable scheduler states.
 *
 * NEEDS_REVIEW is deliberately not resumable here: an uncertain external outcome
 * must be reconciled with the provider/device before any new execution is scheduled.
 */
internal object OwnerScheduleStatusPresentation {
    fun guidance(status: OwnerScheduleStatus, requiresNetwork: Boolean): String =
        when (status) {
            OwnerScheduleStatus.SCHEDULED ->
                if (requiresNetwork) {
                    "নির্ধারিত সময়ে ইন্টারনেট ও WorkManager-এর অনুমতি পাওয়া গেলে task চলবে।"
                } else {
                    "নির্ধারিত সময়ে task চলবে; Offline execution-এর জন্য Local Brain ও skill availability প্রয়োজন।"
                }
            OwnerScheduleStatus.WAITING_FOR_NETWORK ->
                "ইন্টারনেট প্রয়োজন। সংযোগ ফিরে এলে Android WorkManager task চালানোর চেষ্টা করবে।"
            OwnerScheduleStatus.PAUSED_OFFLINE ->
                "Offline অবস্থায় প্রয়োজনীয় Local Brain বা skill প্রস্তুত ছিল না। Owner Resume না করা পর্যন্ত task বন্ধ।"
            OwnerScheduleStatus.NEEDS_OWNER_RESUME ->
                "এই task স্বয়ংক্রিয়ভাবে পুনরায় শুরু হবে না। prerequisite যাচাই করে Owner-কে Resume চাপতে হবে।"
            OwnerScheduleStatus.RUNNING ->
                "Background worker task চালাচ্ছে। Android battery optimization execution দেরি করাতে পারে।"
            OwnerScheduleStatus.APPROVAL_EXECUTING ->
                "Owner approval-এর পর নির্দিষ্ট workflow step চলছে; ফলের receipt না পাওয়া পর্যন্ত পুনরায় চালাবেন না।"
            OwnerScheduleStatus.AWAITING_APPROVAL ->
                "Sensitive step-এর জন্য Owner approval অপেক্ষমাণ। অনুমোদন না পাওয়া পর্যন্ত action চলবে না।"
            OwnerScheduleStatus.NEEDS_REVIEW ->
                "শেষ execution-এর ফল নিশ্চিত নয়। আগে external service/device-এ action-এর অবস্থা যাচাই করুন; blind retry করবেন না।"
            OwnerScheduleStatus.COMPLETED ->
                "Workflow completion receipt সংরক্ষিত হয়েছে।"
            OwnerScheduleStatus.FAILED ->
                "Task ব্যর্থ হয়েছে। Last result পড়ে কারণ ঠিক না করে পুনরায় schedule করবেন না।"
            OwnerScheduleStatus.CANCELLED ->
                "Owner task বাতিল করেছেন। আগের external side effect থাকলে নতুন task তৈরির আগে যাচাই করুন।"
        }
}
