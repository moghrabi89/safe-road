package jo.saferoad.app.platform

/** What stands between the driver and seeing their position. */
enum class LocateStep { ASK_PERMISSION, TURN_ON_LOCATION, SHOW }

fun locateStep(permitted: Boolean, locationOn: Boolean) = when {
    !permitted -> LocateStep.ASK_PERMISSION
    !locationOn -> LocateStep.TURN_ON_LOCATION
    else -> LocateStep.SHOW
}
