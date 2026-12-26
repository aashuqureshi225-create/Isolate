package io.github.isolate.data

import android.os.Parcel
import android.os.Parcelable

/**
 * Lightweight, Binder-safe representation of an installed application in either
 * the Personal (Main) profile or the isolated Work Space profile.
 *
 * App icons are intentionally NOT carried across Binder to prevent
 * TransactionTooLargeException on devices with hundreds of apps.
 */
data class AppEntry(
    val packageName: String,
    val label: String,
    val isSystemApp: Boolean,
    val isInstalledInWork: Boolean,
    val isFrozen: Boolean,
    val isLaunchable: Boolean,
    val isSelf: Boolean = false
) : Parcelable {

    constructor(parcel: Parcel) : this(
        packageName = parcel.readString().orEmpty(),
        label = parcel.readString().orEmpty(),
        isSystemApp = parcel.readByte() != 0.toByte(),
        isInstalledInWork = parcel.readByte() != 0.toByte(),
        isFrozen = parcel.readByte() != 0.toByte(),
        isLaunchable = parcel.readByte() != 0.toByte(),
        isSelf = parcel.readByte() != 0.toByte()
    )

    override fun writeToParcel(parcel: Parcel, flags: Int) {
        parcel.writeString(packageName)
        parcel.writeString(label)
        parcel.writeByte(if (isSystemApp) 1 else 0)
        parcel.writeByte(if (isInstalledInWork) 1 else 0)
        parcel.writeByte(if (isFrozen) 1 else 0)
        parcel.writeByte(if (isLaunchable) 1 else 0)
        parcel.writeByte(if (isSelf) 1 else 0)
    }

    override fun describeContents(): Int = 0

    companion object CREATOR : Parcelable.Creator<AppEntry> {
        override fun createFromParcel(parcel: Parcel): AppEntry = AppEntry(parcel)
        override fun newArray(size: Int): Array<AppEntry?> = arrayOfNulls(size)
    }
}
