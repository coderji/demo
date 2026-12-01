package com.ji.demo;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.os.IBinder;
import android.os.RemoteException;
import android.util.AndroidRuntimeException;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.biometric.BiometricPrompt;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentActivity;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;

public class MainActivity extends FragmentActivity {
    private static final String TAG = "Demo-MainActivity";
    private static final String CHANNEL_ID = "Demo-Notify";
    private static final int ID = 0;
    private static final int REQUEST_POST_NOTIFICATIONS = 1;

    private NotificationManager mNotificationManager;
    private ViewGroup mContent;
    private boolean mDemoBound;

    static {
        System.loadLibrary("demo");
    }

    public static native String getNativeHello();

    private IDemoInterface mIDemoInterface = null;
    private final ServiceConnection mDemoConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            Log.d(TAG, "onServiceConnected");
            mIDemoInterface = IDemoInterface.Stub.asInterface(service);

            Log.d(TAG, "mIDemoInterface:" + mIDemoInterface);
            try {
                mIDemoInterface.setMessage("hello");
                mIDemoInterface.getMessage();
            } catch (RemoteException e) {
                throw new RuntimeException(e);
            }
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            Log.d(TAG, "onServiceDisconnected");
            mIDemoInterface = null;
        }
    };

    private void addButton(String text, View.OnClickListener listener) {
        Button button = new Button(this);
        button.setText(text);
        button.setOnClickListener(listener);
        mContent.addView(button);
    }

    private void testBindService() {
        if (mDemoBound) {
            Log.w(TAG, "testBindService already bound");
            return;
        }
        Intent intent = new Intent();
        intent.setAction("com.ji.demo.AIDL_SERVICE");
        intent.setPackage(getPackageName());
        mDemoBound = bindService(intent, mDemoConnection, BIND_AUTO_CREATE);
        if (!mDemoBound) {
            Log.w(TAG, "testBindService bindService returned false");
        }
    }

    private void testUnbindService() {
        if (!mDemoBound) {
            Log.w(TAG, "testUnbindService not bound");
            return;
        }
        unbindService(mDemoConnection);
        mDemoBound = false;
        mIDemoInterface = null;
    }

    private void testGetInstalledApplications() {
        PackageManager pm = getPackageManager();
        List<ApplicationInfo> apps = pm.getInstalledApplications(0);
        for (ApplicationInfo info : apps) {
            Log.v(TAG, "testGetInstalledApplications " + info);
        }
    }

    private void createNotificationChannel() {
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                getString(R.string.app_name), NotificationManager.IMPORTANCE_DEFAULT);
        mNotificationManager.createNotificationChannel(channel);
    }

    private void testSendNotify() {
        // minSdk is 33, so a notification posted without this grant is dropped silently.
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            Log.w(TAG, "testSendNotify POST_NOTIFICATIONS not granted");
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    REQUEST_POST_NOTIFICATIONS);
            return;
        }

        Notification.Builder builder = new Notification.Builder(this, CHANNEL_ID);
        builder.setContentText(TAG);
        builder.setSmallIcon(android.R.mipmap.sym_def_app_icon);

        PendingIntent intent = PendingIntent.getActivity(this,
                0, new Intent(Intent.ACTION_DIAL), PendingIntent.FLAG_IMMUTABLE);
        Notification.Action.Builder actionBuilder = new Notification.Action.Builder(
                Icon.createWithResource(this, android.R.mipmap.sym_def_app_icon),
                "Action",
                intent);
        builder.addAction(actionBuilder.build());

        mNotificationManager.notify(ID, builder.build());
    }

    private void testCancelNotify() {
        mNotificationManager.cancel(ID);
    }

    private void testBiometric() {
        final BiometricPrompt biometricPrompt = new BiometricPrompt(this,
                ContextCompat.getMainExecutor(this), new BiometricPrompt.AuthenticationCallback() {
            @Override
            public void onAuthenticationError(int errorCode,
                                              @NonNull CharSequence errString) {
                super.onAuthenticationError(errorCode, errString);
                Toast.makeText(getBaseContext(),
                                "Authentication error: " + errString, Toast.LENGTH_SHORT)
                        .show();
            }

            @Override
            public void onAuthenticationSucceeded(
                    @NonNull BiometricPrompt.AuthenticationResult result) {
                super.onAuthenticationSucceeded(result);
                Toast.makeText(getBaseContext(),
                        "Authentication succeeded", Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onAuthenticationFailed() {
                super.onAuthenticationFailed();
                Toast.makeText(getBaseContext(), "Authentication failed",
                                Toast.LENGTH_SHORT)
                        .show();
            }
        });

        final BiometricPrompt.PromptInfo promptInfo = new BiometricPrompt.PromptInfo.Builder()
                .setTitle("NewBiometric login for my app")
                .setSubtitle("Log in using your biometric credential")
                .setNegativeButtonText("Cancel")
                .build();

        biometricPrompt.authenticate(promptInfo);
    }

    private void testProp() {
        try {
            Method get = Class.forName("android.os.SystemProperties")
                    .getDeclaredMethod("get", String.class, String.class);
            String prop = "ro.build.fingerprint";
            String value = (String) get.invoke(null, prop, "Unknown");
            Log.d(TAG, "testProp prop:" + prop + " value:" + value);
        } catch (ClassNotFoundException | NoSuchMethodException | IllegalAccessException |
                 InvocationTargetException e) {
            Log.e(TAG, "testProp", e);
        }
    }

    private void setupTestButtons() {
        addButton("Bind Service", v -> testBindService());
        addButton("Unbind Service", v -> testUnbindService());
        addButton("Installed Apps", v -> testGetInstalledApplications());
        addButton("Send Notify", v -> testSendNotify());
        addButton("Cancel Notify", v -> testCancelNotify());
        addButton("Biometric", v -> testBiometric());
        addButton("Prop", v -> testProp());
        addButton("JE", v -> {
            throw new AndroidRuntimeException("JE");
        });
        addButton("NE", v -> getNativeHello());
        addButton("ANR", v -> {
            try {
                Thread.sleep(15000);
            } catch (InterruptedException e) {
                Log.e(TAG, "anr", e);
            }
        });
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        mContent = findViewById(R.id.main_content);
        mNotificationManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        createNotificationChannel();
        setupTestButtons();
        Log.d(TAG, "onCreate");
    }

    @Override
    protected void onResume() {
        super.onResume();
        Log.d(TAG, "onResume");
    }

    @Override
    protected void onPause() {
        super.onPause();
        Log.d(TAG, "onPause");
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (mDemoBound) {
            unbindService(mDemoConnection);
            mDemoBound = false;
        }
        Log.d(TAG, "onDestroy");
    }
}
