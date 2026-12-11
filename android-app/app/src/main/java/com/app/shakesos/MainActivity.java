package com.app.shakesos;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.location.Location;

import android.os.Build;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.os.Looper;
import android.telephony.SmsManager;
import android.text.InputType;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

public class MainActivity extends AppCompatActivity {
    private SensorManager sensorManager;
    private Sensor accelerometer;
    private ShakeDetector shakeDetector;
    private static final long COOLDOWN_MS = 15000;
    private long lastSosTime = 0;
    private LocationCallback trackingCallback;
    private boolean tracking = false;
    private TextView statusText;
    private int triggerCount = 0;
    private String lastSmsAlertId ="";

    private FusedLocationProviderClient fusedClient;
    private ActivityResultLauncher<String[]> permissionLaucher;
    private static final String SERVER_URL = "https://shake-server.onrender.com";
    private final OkHttpClient httpClient = new OkHttpClient.Builder()
            .connectTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(60,java.util.concurrent.TimeUnit.SECONDS)
            .build();
    private String alertId = "";
    private static final int COUNTDOWN_SECONDS = 5;
    private Button cancelButton;
    private CountDownTimer countDownTimer;
    private boolean countingDown = false;
    private String contactNumber = "";
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        statusText = findViewById(R.id.statusText);

        cancelButton = findViewById(R.id.cancel);
        cancelButton.setOnClickListener(v -> cancelCountDown());

        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        accelerometer = sensorManager .getDefaultSensor(Sensor.TYPE_ACCELEROMETER);

        fusedClient = LocationServices.getFusedLocationProviderClient(this);

        permissionLaucher = registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(),
                result -> updatePermissionStatus());

        requestNeededPermission();

        shakeDetector = new ShakeDetector(()-> {

            if(countingDown) return;
            if (System.currentTimeMillis() - lastSosTime < COOLDOWN_MS) return;
            triggerCount++;
            startCountDown();
        });
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });
        loadContact();
        statusText.setOnLongClickListener(v -> {
            showContactDialog();
            return true;
        });
    }
    @Override
    protected void onResume(){
        super.onResume();
        sensorManager.registerListener(shakeDetector,accelerometer,SensorManager.SENSOR_DELAY_GAME);
        if (statusText.getText().toString().contains("permission is needed")) {
            updatePermissionStatus();
        }
    }
    @Override
    protected void onPause(){
        super.onPause();
        sensorManager.unregisterListener(shakeDetector);

    }
    private Boolean hasSmsPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS)
                == PackageManager.PERMISSION_GRANTED;
    }
    private void loadContact() {
        SharedPreferences prefs = getSharedPreferences("shakesos", MODE_PRIVATE);
        contactNumber = prefs.getString("contact", "");
        if (contactNumber.isEmpty()) showContactDialog();
    }

    private void showContactDialog() {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_PHONE);
        input.setHint("+91XXXXXXXXXX");
        input.setText(contactNumber);

        new AlertDialog.Builder(this)
                .setTitle("Emergency contact number")
                .setMessage("SOS messages will be sent to this number")
                .setView(input)
                .setPositiveButton("Save", (d, w) -> {
                    String n = input.getText().toString().trim();
                    if (n.length() < 10) {
                        statusText.setText("Invalid number. Long-press here to enter again");
                        return;
                    }
                    contactNumber = n;
                    getSharedPreferences("shakesos", MODE_PRIVATE)
                            .edit().putString("contact", n).apply();
                    updatePermissionStatus();
                    statusText.append("\nContact: " + n);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
    private void requestNeededPermission() {
        java.util.List<String> needed = new java.util.ArrayList<>();
        if (!hasLocationPermission()) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION);
            needed.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        }
        if(!hasSmsPermission()) {
            needed.add(Manifest.permission.SEND_SMS);
        }
        if(!needed.isEmpty()) {
            permissionLaucher.launch(needed.toArray(new String[0]));
        } else {
            updatePermissionStatus();
        }
    }
    @SuppressLint("MissingPermission")
    private void startTracking() {
        if (tracking || !hasLocationPermission()) return;
        tracking = true;

        LocationRequest req = new LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5000)
                .setMinUpdateIntervalMillis(3000)
                .build();

        trackingCallback = new LocationCallback() {
            @Override
            public void onLocationResult(LocationResult result){
                Location loc = result.getLastLocation();
                if (loc == null || !tracking) return;
                sendLocation(loc.getLatitude(),loc.getLongitude());
                statusText.setText("Live tracking ON\n Alert : " + alertId
                    + "\nLat : " + loc.getLatitude()
                    + "\nLng : " + loc.getLongitude()
                    + "\nAccuracy : " + Math.round(loc.getAccuracy()) + " m " );
            }
        };
        fusedClient.requestLocationUpdates(req, trackingCallback, Looper.getMainLooper());

        cancelButton.setText("I'M SAFE");
        cancelButton.setVisibility(android.view.View.VISIBLE);

    }
    private void stopTracking() {
        if (trackingCallback != null) {
            fusedClient.removeLocationUpdates(trackingCallback);
            trackingCallback = null;
        }
        tracking = false;
        cancelButton.setVisibility(android.view.View.GONE);
        statusText.setText("You are marked safe. Tracking stopped.");
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (trackingCallback != null) fusedClient.removeLocationUpdates(trackingCallback);
    }
    private void updatePermissionStatus() {
        if (countingDown) return;
        if (!hasLocationPermission()) {
            statusText.setText("location permission is needed for sos");
        } else if (!hasSmsPermission()) {
            statusText.setText("SMS permission is needed to alert your contact");
        } else {
            statusText.setText(" Shake your phone 3 times to" +
                    "                    send an sos ");
        }
    }
    private boolean hasLocationPermission(){
        return ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }
    private void startCountDown(){
        countingDown = true;
        alertId = java.util.UUID.randomUUID().toString().substring(0,8);
        cancelButton.setVisibility(android.view.View.VISIBLE);
        cancelButton.setText("CANCEL");

        countDownTimer = new CountDownTimer(COUNTDOWN_SECONDS * 1000L , 1000){
            @Override
            public void onTick(long millisLeft) {
                statusText.setText("Sending SOS in " + (millisLeft / 1000 + 1) + "...");
            }
            @Override
            public void onFinish(){
                countingDown = false;
                lastSosTime = System.currentTimeMillis();
                cancelButton.setVisibility(android.view.View.GONE);
                statusText.setText("SOS triggered! Getting location....");
                fetchLocation();
            }
        }.start();
    }
    private void cancelCountDown(){
        if (tracking) { stopTracking(); return; }
        if (countDownTimer != null) countDownTimer.cancel();
        countingDown = false;
        cancelButton.setVisibility(android.view.View.GONE);
        statusText.setText("SOS cancelled");
    }
    @SuppressLint("MissingPermission")
    private void fetchLocation() {
        if (!hasLocationPermission()) {
            permissionLaucher.launch(new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
            });
            return;
        }
        fusedClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                .addOnSuccessListener(location -> {
                    if (location != null) {
                        onLocationReady(location, false);
                    } else {
                        tryLastLocation();
                    }
                })
                .addOnFailureListener(e -> tryLastLocation());
    }

    @SuppressLint("MissingPermission")
    private void tryLastLocation() {
        statusText.setText("Fresh GPS failed. Trying last known location...");
        fusedClient.getLastLocation()
                .addOnSuccessListener(location -> {
                    if (location != null) {
                        onLocationReady(location, true);
                    } else {
                        noLocation();
                    }
                })
                .addOnFailureListener(e -> noLocation());
    }

    private void noLocation() {
        statusText.setText("Could not get location. Is Location on?");
        sendSms(null, null);
        startTracking();
    }

    private void onLocationReady(Location location, boolean lastKnown) {
        double lat = location.getLatitude();
        double lng = location.getLongitude();
        statusText.setText("Alert : " + alertId
                + (lastKnown ? "  (last known location)" : "")
                + "\nLat : " + lat
                + "\nLng : " + lng
                + "\nAccuracy : " + Math.round(location.getAccuracy()) + " m");
        sendLocation(lat, lng);
        sendSms(lat, lng);
        startTracking();
    }
    private void sendLocation(double lat , double lng) {
        try{
            JSONObject json = new JSONObject();
            json.put("alertId" ,alertId);
            json.put("lat", lat);
            json.put("lng", lng);

            RequestBody body = RequestBody.create(
                    json.toString(), MediaType.parse("application/json"));
            Request request = new Request.Builder()
                    .url(SERVER_URL + "/api/location")
                    .post(body)
                    .build();
            httpClient.newCall(request).enqueue(new Callback(){
                @Override
                public void onFailure(Call call, IOException e ){
                    runOnUiThread(()-> statusText.append("\nServer : failed (" + e.getMessage() + ")"));
                }
                @Override
                public void onResponse(Call call,Response response) {
                    final boolean ok = response.isSuccessful();
                    final int code = response.code();
                    response.close();
                    runOnUiThread(() -> statusText.append(
                            ok ? "\nServer : sent" : "\n server : error" + code));
                }
            });
        }catch(JSONException e){
            statusText.append("\n Could not build request");
        }
    }
    private void sendSms(Double lat,Double lng) {
        if (contactNumber.isEmpty()) {
            statusText.append("\nNo emergency contact set");
            return;
        }
        if (alertId.equals(lastSmsAlertId)) return;
        lastSmsAlertId = alertId;
        if(ContextCompat.checkSelfPermission(this,Manifest.permission.SEND_SMS)
                !=PackageManager.PERMISSION_GRANTED){
            statusText.append("\n SMS permission needed");
            return;
        }
        try{
            String msg = "SOS! I need help. Track my live location: "
                    + SERVER_URL + "/track.html?id=" +alertId;
            if(lat != null && lng != null) {
                msg += "\n My location : https://maps.google.com/?q=" + lat + "," + lng;
            }else {
                msg += "\n My exact location is not available yet.";
            }
            SmsManager sms = Build.VERSION.SDK_INT >= 31
                    ? getSystemService(SmsManager.class)
                    : SmsManager.getDefault();
            sms.sendMultipartTextMessage(contactNumber,null , sms.divideMessage(msg),null,null);
            statusText.append("\n SMS sent to contact");
        }catch(Exception e){
            statusText.append("\n SMS failed: " + e.getMessage());
        }
    }
}
