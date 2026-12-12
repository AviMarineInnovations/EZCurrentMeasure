package `in`.avimarine.seawatercurrentmeasure

/**
 * This file is part of an
 * Avi Marine Innovations project: SeaWaterCurrentMeasure
 * first created by aayaffe on 14/09/2019.
 */


import android.app.ActivityManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.location.Location;
import android.os.*
import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import android.util.Log;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.tasks.OnCompleteListener;
import com.google.android.gms.tasks.Task;

/**
 * A bound and started service that is promoted to a foreground service when location updates have
 * been requested and all clients unbind.
 *
 * For apps running in the background on "O" devices, location is computed only once every 10
 * minutes and delivered batched every 30 minutes. This restriction applies even to apps
 * targeting "N" or lower which are run on "O" devices.
 *
 * This sample show how to use a long-running service for location updates. When an activity is
 * bound to this service, frequent location updates are permitted. When the activity is removed
 * from the foreground, the service promotes itself to a foreground service, and location updates
 * continue. When the activity comes back to the foreground, the foreground service stops, and the
 * notification assocaited with that service is removed.
 */
class LocationUpdatesService:Service() {

    private var AutoFinishInterval = 0L
    private var autoStartInterval = 0L
    private var delayedStartTime = 0L
    private var StartTime = 0L


    private val mBinder = LocalBinder()
    /**
     * Used to check whether the bound activity has really gone away and not unbound as part of an
     * orientation change. We create a foreground service notification only if the former takes
     * place.
     */
    private var mChangingConfiguration = false
    private lateinit var mNotificationManager:NotificationManager
    /**
     * Contains parameters used by {@link com.google.android.gms.location.FusedLocationProviderApi}.
     */
    private lateinit var mLocationRequest:LocationRequest
    /**
     * Provides access to the Fused Location Provider API.
     */
    private lateinit var mFusedLocationClient:FusedLocationProviderClient
    /**
     * Callback for changes in location.
     */
    private lateinit var mLocationCallback:LocationCallback
    private lateinit var mServiceHandler:Handler
    /**
     * The current location.
     */
    private lateinit var mLocation:Location
    /**
     * Returns the {@link NotificationCompat} used as part of the foreground service.
     */
    private// Extra to help us figure out if we arrived in onStartCommand via the notification or not.
    // The PendingIntent that leads to a call to onStartCommand() in this service.
    // The PendingIntent to launch activity.
    // Set the Channel ID for Android O.
    // Channel ID
    val notification:Notification
        get() {
            val stopIntent = Intent(this, LocationUpdatesService::class.java)
            val launchIntent = Intent(this, MainActivity::class.java)
            launchIntent.action = Intent.ACTION_MAIN;
            launchIntent.addCategory(Intent.CATEGORY_LAUNCHER);
            val text = if (this::mLocation.isInitialized) Utils.getLocationText(mLocation) else ""
            stopIntent.putExtra(EXTRA_STOPPED_FROM_NOTIFICATION, true)
            val servicePendingIntent = PendingIntent.getService(this, 0, stopIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val activityPendingIntent = PendingIntent.getActivity(this, 0,
                launchIntent, PendingIntent.FLAG_IMMUTABLE)
            val builder = NotificationCompat.Builder(this, CHANNEL_ID)
                .addAction(R.drawable.ic_launch, getString(R.string.launch_activity),
                    activityPendingIntent)
                .addAction(R.drawable.ic_cancel, getString(R.string.stop_measurement),
                    servicePendingIntent)
                .setContentTitle(Utils.getLocationTitle(StartTime , AutoFinishInterval, delayedStartTime, autoStartInterval))
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setTicker(text)
                .setWhen(System.currentTimeMillis())
            return builder.build()
        }
    override fun onCreate() {
        mFusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        mLocationCallback = object:LocationCallback() {
            override fun onLocationResult(locationResult:LocationResult) {
                super.onLocationResult(locationResult)
                onNewLocation(locationResult.getLastLocation())
            }
        }
        createLocationRequest()
        getLastLocation()
        val handlerThread = HandlerThread(TAG)
        handlerThread.start()
        mServiceHandler = Handler(handlerThread.getLooper())
        mNotificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        // Android O requires a Notification Channel.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
        {
            val name = getString(R.string.app_name)
            // Create the channel for the notification
            val mChannel = NotificationChannel(CHANNEL_ID, name, NotificationManager.IMPORTANCE_DEFAULT)
            mChannel.setSound(null,null)
            // Set the Notification Channel for the Notification Manager.
            mNotificationManager.createNotificationChannel(mChannel)
        }
    }
    override fun onStartCommand(intent:Intent, flags:Int, startId:Int):Int {
        Log.i(TAG, "Service started")
        val stoppedFromNotification = intent.getBooleanExtra(EXTRA_STOPPED_FROM_NOTIFICATION,
            false)
        // We got here because the user decided to quit the measurement from the notification.
        if (stoppedFromNotification)
        {
            Log.d(TAG,"Stopped from notification")
            stopMeasurement()
            removeLocationUpdates()
            stopSelf()
        } else {
            // Started by requestLocationUpdates() while the activity is visible. A "location" type
            // foreground service may only be started from an eligible (visible) state on Android
            // 14+, so promote right away instead of when the last client unbinds, by which time
            // the app is already in the background.
            promoteToForeground()
        }
        // Tells the system to not try to recreate the service after it has been killed.
        return START_NOT_STICKY
    }


    private fun promoteToForeground() {
        try {
            startForeground(NOTIFICATION_ID, notification)
        } catch (e: Exception) {
            // E.g. the app is not in a state allowed to start a location foreground service.
            // Stop the service, otherwise the system crashes the app for not calling startForeground().
            Log.e(TAG, "Could not start foreground service", e)
            stopSelf()
        }
    }

    override fun onConfigurationChanged(newConfig:Configuration) {
        super.onConfigurationChanged(newConfig)
        mChangingConfiguration = true
    }
    override fun onBind(intent:Intent):IBinder {
        // Called when a client (MainActivity in case of this sample) comes to the foreground
        // and binds with this service. The service should cease to be a foreground service
        // when that happens.
        Log.i(TAG, "in onBind()")
        mChangingConfiguration = false
        return mBinder
    }
    override fun onRebind(intent:Intent) {
        // Called when a client (MainActivity in case of this sample) returns to the foreground
        // and binds once again with this service. The service should cease to be a foreground
        // service when that happens.
        Log.i(TAG, "in onRebind()")
        mChangingConfiguration = false
        super.onRebind(intent)
    }
    override fun onUnbind(intent:Intent):Boolean {
        Log.i(TAG, "Last client unbound from service")
        // Called when the last client (MainActivity) unbinds from this service. The service is
        // already a foreground service while a measurement runs (see promoteToForeground()), so
        // nothing to do here. Do NOT call startForeground() from here: the app is in the
        // background by now and Android 14+ rejects starting a location FGS from that state.
        return true // Ensures onRebind() is called when a client re-binds.
    }
    override fun onDestroy() {
        Log.d(TAG, "Service Destroyed")
        mServiceHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
    /**
     * Makes a request for location updates. Note that in this sample we merely log the
     * {@link SecurityException}.
     */
    fun requestLocationUpdates() {
        Log.i(TAG, "Requesting location updates")
        Utils.setRequestingLocationUpdates(this, true)
        // Must be called while the app is visible; onStartCommand() then calls startForeground().
        ContextCompat.startForegroundService(this,
            Intent(getApplicationContext(), LocationUpdatesService::class.java))
        try
        {
            mFusedLocationClient.requestLocationUpdates(mLocationRequest,
                mLocationCallback, Looper.myLooper())
        }
        catch (unlikely:SecurityException) {
            Utils.setRequestingLocationUpdates(this, false)
            Log.e(TAG, "Lost location permission. Could not request updates. " + unlikely)
        }
    }
    /**
     * Removes location updates. Note that in this sample we merely log the
     * {@link SecurityException}.
     */
    fun removeLocationUpdates() {
        Log.i(TAG, "Removing location updates")
        try
        {
            mFusedLocationClient.removeLocationUpdates(mLocationCallback)
            Utils.setRequestingLocationUpdates(this, false)
            // The activity may still be bound, in which case stopSelf() alone would leave the
            // service (and its ongoing notification) in the foreground.
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        catch (unlikely:SecurityException) {
            Utils.setRequestingLocationUpdates(this, true)
            Log.e(TAG, "Lost location permission. Could not remove updates. " + unlikely)
        }
    }
    private fun getLastLocation() {
        try
        {
            mFusedLocationClient.getLastLocation()
                .addOnCompleteListener(object: OnCompleteListener<Location> {
                    override fun onComplete(@NonNull task:Task<Location>) {
                        if (task.isSuccessful() && task.getResult() != null)
                        {
                            mLocation = task.getResult()!!
                        }
                        else
                        {
                            Log.w(TAG, "Failed to get location.")
                        }
                    }
                })
        }
        catch (unlikely:SecurityException) {
            Log.e(TAG, "Lost location permission." + unlikely)
        }
    }
    private fun onNewLocation(location:Location?) {
        if (location==null) return
        mLocation = location
        // Notify anyone listening for broadcasts about the new location.
        val intent = Intent(ACTION_BROADCAST)
        intent.putExtra(EXTRA_LOCATION, location)
        LocalBroadcastManager.getInstance(getApplicationContext()).sendBroadcast(intent)
        // Update notification content if running as a foreground service.
        updateNotification()
    }

    private fun stopMeasurement() {
        val intent = Intent(ACTION_BROADCAST)
        intent.putExtra(EXTRA_STOP_MEASUREMENT, true)
        LocalBroadcastManager.getInstance(getApplicationContext()).sendBroadcast(intent)
    }
    /**
     * Sets the location request parameters.
     */
    private fun createLocationRequest() {
        mLocationRequest = LocationRequest()
        mLocationRequest.setInterval(UPDATE_INTERVAL_IN_MILLISECONDS)
        mLocationRequest.setFastestInterval(FASTEST_UPDATE_INTERVAL_IN_MILLISECONDS)
        mLocationRequest.setPriority(LocationRequest.PRIORITY_HIGH_ACCURACY)
    }
    /**
     * Class used for the client Binder. Since this service runs in the same process as its
     * clients, we don't need to deal with IPC.
     */
    inner class LocalBinder:ForegroundServiceBinder,Binder() {
        override public fun updateTime(autoFinishInterval: Long, delayedStartInterval: Long, delayedStartT: Long, startTime: Long) {
            Log.d(TAG,"Autofinishinterval: " + autoFinishInterval + " Starttime: " + startTime)
            AutoFinishInterval = autoFinishInterval
            autoStartInterval = delayedStartInterval
            delayedStartTime = delayedStartT
            StartTime = startTime
        }

        override public fun stop() {
            Log.d(TAG, "Stopping")
            removeLocationUpdates()
            stopSelf()
        }

        internal val service:LocationUpdatesService
            get() {
                return this@LocationUpdatesService
            }
    }
    /**
     * Returns true if this is a foreground service.
     *
     * @param context The {@link Context}.
     */
    fun serviceIsRunningInForeground(context:Context):Boolean {
        val manager = context.getSystemService(
            Context.ACTIVITY_SERVICE) as ActivityManager
        for (service in manager.getRunningServices(
            Integer.MAX_VALUE))
        {
            if (LocationUpdatesService::class.qualifiedName.equals(service.service.getClassName()))
            {
                if (service.foreground)
                {
                    return true
                }
            }
        }
        return false
    }
    companion object {
        private val PACKAGE_NAME = "com.google.android.gms.location.sample.locationupdatesforegroundservice"
        private val TAG = LocationUpdatesService::class.java!!.getSimpleName()
        /**
         * The name of the channel for notifications.
         */
        private val CHANNEL_ID = "channel_01"
        internal val ACTION_BROADCAST = PACKAGE_NAME + ".broadcast"
        internal val EXTRA_LOCATION = PACKAGE_NAME + ".location"
        private val EXTRA_STOPPED_FROM_NOTIFICATION = (PACKAGE_NAME + ".stopped_from_notification")
        internal val EXTRA_STOP_MEASUREMENT = PACKAGE_NAME + ".stop"
        /**
         * The desired interval for location updates. Inexact. Updates may be more or less frequent.
         */
        private val UPDATE_INTERVAL_IN_MILLISECONDS:Long = 1000
        /**
         * The fastest rate for active location updates. Updates will never be more frequent
         * than this value.
         */
        private val FASTEST_UPDATE_INTERVAL_IN_MILLISECONDS = UPDATE_INTERVAL_IN_MILLISECONDS / 2
        /**
         * The identifier for the notification displayed for the foreground service.
         */
        private val NOTIFICATION_ID = 12345678
    }
    inner class CountDownButtonTimer(countDownInterval: Long, interval: Long) :
        CountDownTimer(countDownInterval, interval) {
        override fun onFinish() {
            // Nothing to do for now
        }

        override fun onTick(elapsedTime: Long) {
            updateNotification()
        }
    }

    private fun updateNotification() {
        if (serviceIsRunningInForeground(this))
        {
            mNotificationManager.notify(NOTIFICATION_ID, notification)
        }
    }
}