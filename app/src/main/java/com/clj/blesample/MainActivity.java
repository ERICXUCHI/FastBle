package com.clj.blesample;

import android.Manifest;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothGatt;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Log;
import android.view.View;
import android.view.animation.Animation;
import android.view.animation.AnimationUtils;
import android.view.animation.LinearInterpolator;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.clj.blesample.adapter.DeviceAdapter;
import com.clj.blesample.comm.ObserverManager;
import com.clj.blesample.operation.CharacteristicOperationFragment;
import com.clj.blesample.operation.OperationActivity;
import com.clj.blesample.operation.ServiceListFragment;
import com.clj.blesample.utils.FileUtils;
import com.clj.fastble.BleManager;
import com.clj.fastble.callback.BleGattCallback;
import com.clj.fastble.callback.BleMtuChangedCallback;
import com.clj.fastble.callback.BleRssiCallback;
import com.clj.fastble.callback.BleScanCallback;
import com.clj.fastble.callback.BleWriteCallback;
import com.clj.fastble.data.BleDevice;
import com.clj.fastble.exception.BleException;
import com.clj.fastble.scan.BleScanRuleConfig;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;


public class MainActivity extends AppCompatActivity implements View.OnClickListener {

    private static final String TAG = MainActivity.class.getSimpleName();
    private static final int REQUEST_CODE_OPEN_GPS = 1;
    private static final int REQUEST_CODE_PERMISSION_LOCATION = 2;
    private static final int REQUEST_CODE_PERMISSION_STORAGE = 3;

    private LinearLayout layout_setting;
    private TextView txt_setting;
    private Button btn_scan;
    private Button btn_connect_all;
    private Button btn_reset_all;
    private Button btn_start_collection_all;
    private Button btn_disconnect_all;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private EditText et_name, et_mac, et_uuid;
    // 新增：主页文件名前缀输入框
    private EditText et_file_prefix;
    private Switch sw_auto;
    private ImageView img_loading;

    private Animation operatingAnim;
    private DeviceAdapter mDeviceAdapter;
    private ProgressDialog progressDialog;
    
    // 静态变量保存Application Context，供BLE回调使用
    private static Context appContext;
    // 静态变量保存用户设置的文件名前缀
    private static String filePrefix = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Log.d(TAG, "MainActivity onCreate被调用");
        setContentView(R.layout.activity_main);
        initView();

        // 恢复BLE初始化，因为需要扫描蓝牙
        BleManager.getInstance().init(getApplication());
        BleManager.getInstance()
                .enableLog(true)
                .setReConnectCount(1, 5000)
                .setConnectOverTime(20000)
                .setOperateTimeout(5000);
        
        // 测试文件保存功能
//        Log.d(TAG, "开始测试文件保存功能");
//        FileUtils.testFileSave(this);
        
        // 移除自动会话创建，改为在点击通知时创建
        
        // 检查存储权限
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            int writePermission = ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE);
            Log.d(TAG, "写入权限状态: " + (writePermission == PackageManager.PERMISSION_GRANTED ? "已授予" : "未授予"));
        }
        
        // 保存Application Context供BLE回调使用
        appContext = getApplicationContext();
        
        Log.d(TAG, "MainActivity已创建，准备就绪");
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        Log.d(TAG, "MainActivity onNewIntent被调用");
        setIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Log.d(TAG, "MainActivity onResume被调用");
        
        // 恢复showConnectedDevice，现在应该安全了
        try {
            showConnectedDevice();
        } catch (Exception e) {
            Log.e(TAG, "showConnectedDevice时出错: " + e.getMessage());
        }
        
        // 安全地检查通知状态
        try {
            if (com.clj.blesample.operation.CharacteristicOperationFragment.isNotificationActive()) {
                String status = com.clj.blesample.operation.CharacteristicOperationFragment.getNotificationStatus();
                Log.d(TAG, "检测到后台通知正在运行: " + status);
                Toast.makeText(this, "后台通知正在运行: " + status, Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Log.e(TAG, "检查通知状态时出错: " + e.getMessage());
        }
        
        Log.d(TAG, "MainActivity onResume完成");
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        android.util.Log.d(TAG, "MainActivity onDestroy被调用");
        // 完全避免BLE管理器的销毁，防止崩溃
        // if (isFinishing()) {
        //     BleManager.getInstance().disconnectAllDevice();
        //     BleManager.getInstance().destroy();
        // }
    }
    
    // 静态方法供BLE回调使用
    public static Context getAppContext() {
        return appContext;
    }

    // 静态方法：提供当前用户设置的文件名前缀
    public static String getFilePrefix() {
        return filePrefix;
    }

    @Override
    public void onClick(View v) {
        if (v.getId() == R.id.btn_scan) {
            if (btn_scan.getText().equals(getString(R.string.start_scan))) {
                checkPermissions();
            } else if (btn_scan.getText().equals(getString(R.string.stop_scan))) {
                BleManager.getInstance().cancelScan();
            }
        } else if (v.getId() == R.id.txt_setting) {
            if (layout_setting.getVisibility() == View.VISIBLE) {
                layout_setting.setVisibility(View.GONE);
                txt_setting.setText(getString(R.string.expand_search_settings));
            } else {
                layout_setting.setVisibility(View.VISIBLE);
                txt_setting.setText(getString(R.string.retrieve_search_settings));
            }
        } else if (v.getId() == R.id.btn_connect_all) {
            connectAllDevices();
        } else if (v.getId() == R.id.btn_reset_all) {
            resetAllSensorDevices();
        } else if (v.getId() == R.id.btn_start_collection_all) {
            startCollectionAll();
        } else if (v.getId() == R.id.btn_disconnect_all) {
            disconnectAllDevices();
        }
    }

    private void initView() {
        Toolbar toolbar = (Toolbar) findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);

        btn_scan = (Button) findViewById(R.id.btn_scan);
        btn_scan.setText(getString(R.string.start_scan));
        btn_scan.setOnClickListener(this);

        btn_connect_all = (Button) findViewById(R.id.btn_connect_all);
        btn_connect_all.setOnClickListener(this);

        btn_reset_all = (Button) findViewById(R.id.btn_reset_all);
        btn_reset_all.setOnClickListener(this);

        btn_start_collection_all = (Button) findViewById(R.id.btn_start_collection_all);
        btn_start_collection_all.setOnClickListener(this);

        btn_disconnect_all = (Button) findViewById(R.id.btn_disconnect_all);
        btn_disconnect_all.setOnClickListener(this);

        et_name = (EditText) findViewById(R.id.et_name);
        et_mac = (EditText) findViewById(R.id.et_mac);
        et_uuid = (EditText) findViewById(R.id.et_uuid);
        et_file_prefix = (EditText) findViewById(R.id.et_file_prefix);
        sw_auto = (Switch) findViewById(R.id.sw_auto);

        // 监听文件名前缀输入变化，实时更新静态变量
        if (et_file_prefix != null) {
            et_file_prefix.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) { }

                @Override
                public void afterTextChanged(Editable s) {
                    filePrefix = s.toString().trim();
                }
            });
        }

        layout_setting = (LinearLayout) findViewById(R.id.layout_setting);
        txt_setting = (TextView) findViewById(R.id.txt_setting);
        txt_setting.setOnClickListener(this);
        layout_setting.setVisibility(View.GONE);
        txt_setting.setText(getString(R.string.expand_search_settings));

        img_loading = (ImageView) findViewById(R.id.img_loading);
        operatingAnim = AnimationUtils.loadAnimation(this, R.anim.rotate);
        operatingAnim.setInterpolator(new LinearInterpolator());
        progressDialog = new ProgressDialog(this);

        mDeviceAdapter = new DeviceAdapter(this);
        mDeviceAdapter.setOnDeviceClickListener(new DeviceAdapter.OnDeviceClickListener() {
            @Override
            public void onConnect(BleDevice bleDevice) {
                if (!BleManager.getInstance().isConnected(bleDevice)) {
                    BleManager.getInstance().cancelScan();
                    connect(bleDevice);
                }
            }

            @Override
            public void onDisConnect(final BleDevice bleDevice) {
                if (BleManager.getInstance().isConnected(bleDevice)) {
                    // 用户主动点击断开时，先停止采集再断开连接
                    ServiceListFragment.stopCollectionForDevice(MainActivity.this, bleDevice, false);
                    BleManager.getInstance().disconnect(bleDevice);
                }
            }

            @Override
            public void onDetail(BleDevice bleDevice) {
                if (BleManager.getInstance().isConnected(bleDevice)) {
                    Intent intent = new Intent(MainActivity.this, OperationActivity.class);
                    intent.putExtra(OperationActivity.KEY_DATA, bleDevice);
                    startActivity(intent);
                }
            }
        });
        ListView listView_device = (ListView) findViewById(R.id.list_device);
        listView_device.setAdapter(mDeviceAdapter);
    }

    private void showConnectedDevice() {
        try {
            List<BleDevice> deviceList = BleManager.getInstance().getAllConnectedDevice();
            if (mDeviceAdapter != null) {
                for (BleDevice bleDevice : deviceList) {
                    mDeviceAdapter.addDevice(bleDevice);
                }
                mDeviceAdapter.notifyDataSetChanged();
            }
        } catch (Exception e) {
            Log.e(TAG, "showConnectedDevice出错: " + e.getMessage());
        }
    }

    private void setScanRule() {
        String[] uuids;
        String str_uuid = et_uuid.getText().toString();
        if (TextUtils.isEmpty(str_uuid)) {
            uuids = null;
        } else {
            uuids = str_uuid.split(",");
        }
        UUID[] serviceUuids = null;
        if (uuids != null && uuids.length > 0) {
            serviceUuids = new UUID[uuids.length];
            for (int i = 0; i < uuids.length; i++) {
                String name = uuids[i];
                String[] components = name.split("-");
                if (components.length != 5) {
                    serviceUuids[i] = null;
                } else {
                    serviceUuids[i] = UUID.fromString(uuids[i]);
                }
            }
        }

        String[] names;
        String str_name = et_name.getText().toString();
        if (TextUtils.isEmpty(str_name)) {
            // 暂时不设置过滤规则，显示所有设备
            names = null;
        } else {
            names = str_name.split(",");
        }

        String mac = et_mac.getText().toString();

        boolean isAutoConnect = sw_auto.isChecked();

        BleScanRuleConfig scanRuleConfig = new BleScanRuleConfig.Builder()
                .setServiceUuids(serviceUuids)      // 只扫描指定的服务的设备，可选
                .setDeviceName(true, names)   // 只扫描指定广播名的设备，可选
                .setDeviceMac(mac)                  // 只扫描指定mac的设备，可选
                .setAutoConnect(isAutoConnect)      // 连接时的autoConnect参数，可选，默认false
                .setScanTimeOut(10000)              // 扫描超时时间，可选，默认10秒
                .build();
        BleManager.getInstance().initScanRule(scanRuleConfig);
    }

    private static boolean isImuEcgPpgPrefix(String deviceName) {
        if (deviceName == null) {
            return false;
        }
        String l = deviceName.toLowerCase(Locale.ROOT);
        return l.startsWith("imu") || l.startsWith("ecg") || l.startsWith("ppg");
    }

    private void startScan() {
        BleManager.getInstance().scan(new BleScanCallback() {
            @Override
            public void onScanStarted(boolean success) {
                mDeviceAdapter.clearScanDevice();
                mDeviceAdapter.notifyDataSetChanged();
                img_loading.startAnimation(operatingAnim);
                img_loading.setVisibility(View.VISIBLE);
                btn_scan.setText(getString(R.string.stop_scan));
            }

            @Override
            public void onLeScan(BleDevice bleDevice) {
                super.onLeScan(bleDevice);
            }

            @Override
            public void onScanning(BleDevice bleDevice) {
                String deviceName = bleDevice.getName();
                Log.d(TAG, "扫描到设备: " + (deviceName != null ? deviceName : "未知设备") + " MAC: " + bleDevice.getMac());
                
                if (deviceName != null && isImuEcgPpgPrefix(deviceName)) {
                    Log.d(TAG, "✓ 显示设备: " + deviceName + " (IMU/ECG/PPG)");
                    mDeviceAdapter.addDevice(bleDevice);
                    mDeviceAdapter.notifyDataSetChanged();
                } else {
                    Log.d(TAG, "✗ 跳过设备: " + deviceName);
                }
            }

            @Override
            public void onScanFinished(List<BleDevice> scanResultList) {
                img_loading.clearAnimation();
                img_loading.setVisibility(View.INVISIBLE);
                btn_scan.setText(getString(R.string.start_scan));
            }
        });
    }

    private void connect(final BleDevice bleDevice) {
        connect(bleDevice, null);
    }

    /**
     * @param batchPersonName 非空时：连接成功后按「姓名+设备名+时间戳」建文件并开启 NUS 通知(6e400003) 与可写通道(6e400002 就绪)
     */
    private void connect(final BleDevice bleDevice, final String batchPersonName) {
        BleManager.getInstance().connect(bleDevice, new BleGattCallback() {
            @Override
            public void onStartConnect() {
                progressDialog.show();
            }

            @Override
            public void onConnectFail(BleDevice bleDevice, BleException exception) {
                img_loading.clearAnimation();
                img_loading.setVisibility(View.INVISIBLE);
                btn_scan.setText(getString(R.string.start_scan));
                progressDialog.dismiss();
                Toast.makeText(MainActivity.this, getString(R.string.connect_fail), Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onConnectSuccess(BleDevice bleDevice, BluetoothGatt gatt, int status) {
                progressDialog.dismiss();
                ServiceListFragment.clearNotifyStatus(bleDevice);
                CharacteristicOperationFragment.clearNotifyStatus(bleDevice);
                mDeviceAdapter.addDevice(bleDevice);
                mDeviceAdapter.notifyDataSetChanged();

                if (batchPersonName != null && !batchPersonName.isEmpty()
                        && ServiceListFragment.isNusSensorDevice(bleDevice)) {
                    boolean opened = ServiceListFragment.openBatchNusStream(MainActivity.this, bleDevice, batchPersonName);
                    if (opened) {
                        FileUtils.appendSessionLog(bleDevice.getMac(), "[事件] 批量连接已建立会话并开启 NUS");
                    }
                }
            }

            @Override
            public void onDisConnected(boolean isActiveDisConnected, BleDevice bleDevice, BluetoothGatt gatt, int status) {
                progressDialog.dismiss();

                // ServiceListFragment.stopCollectionForDevice(MainActivity.this, bleDevice, false);

                mDeviceAdapter.removeDevice(bleDevice);
                mDeviceAdapter.notifyDataSetChanged();

                // if (isActiveDisConnected) {
                //     // Toast.makeText(MainActivity.this, getString(R.string.active_disconnected), Toast.LENGTH_SHORT).show();
                // } else {
                //     Toast.makeText(MainActivity.this, getString(R.string.disconnected), Toast.LENGTH_SHORT).show();
                //     ObserverManager.getInstance().notifyObserver(bleDevice);
                // }

            }
        });
    }

    private void readRssi(BleDevice bleDevice) {
        BleManager.getInstance().readRssi(bleDevice, new BleRssiCallback() {
            @Override
            public void onRssiFailure(BleException exception) {
                Log.i(TAG, "onRssiFailure" + exception.toString());
            }

            @Override
            public void onRssiSuccess(int rssi) {
                Log.i(TAG, "onRssiSuccess: " + rssi);
            }
        });
    }

    private void setMtu(BleDevice bleDevice, int mtu) {
        BleManager.getInstance().setMtu(bleDevice, mtu, new BleMtuChangedCallback() {
            @Override
            public void onSetMTUFailure(BleException exception) {
                Log.i(TAG, "onsetMTUFailure" + exception.toString());
            }

            @Override
            public void onMtuChanged(int mtu) {
                Log.i(TAG, "onMtuChanged: " + mtu);
            }
        });
    }

    @Override
    public final void onRequestPermissionsResult(int requestCode,
                                                 @NonNull String[] permissions,
                                                 @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        switch (requestCode) {
            case REQUEST_CODE_PERMISSION_LOCATION:
                if (grantResults.length > 0) {
                    for (int i = 0; i < grantResults.length; i++) {
                        if (grantResults[i] == PackageManager.PERMISSION_GRANTED) {
                            onPermissionGranted(permissions[i]);
                        }
                    }
                }
                break;
            case REQUEST_CODE_PERMISSION_STORAGE:
                if (grantResults.length > 0) {
                    for (int i = 0; i < grantResults.length; i++) {
                        if (grantResults[i] == PackageManager.PERMISSION_GRANTED) {
                            Log.d(TAG, "存储权限已授予: " + permissions[i]);
                        } else {
                            Log.w(TAG, "存储权限被拒绝: " + permissions[i]);
                        }
                    }
                }
                break;
        }
    }

    private void checkPermissions() {
        BluetoothAdapter bluetoothAdapter = BluetoothAdapter.getDefaultAdapter();
        if (!bluetoothAdapter.isEnabled()) {
            Toast.makeText(this, getString(R.string.please_open_blue), Toast.LENGTH_SHORT).show();
            return;
        }

        // 检查位置权限
        String[] locationPermissions = {Manifest.permission.ACCESS_FINE_LOCATION};
        List<String> permissionDeniedList = new ArrayList<>();
        for (String permission : locationPermissions) {
            int permissionCheck = ContextCompat.checkSelfPermission(this, permission);
            if (permissionCheck == PackageManager.PERMISSION_GRANTED) {
                onPermissionGranted(permission);
            } else {
                permissionDeniedList.add(permission);
            }
        }
        if (!permissionDeniedList.isEmpty()) {
            String[] deniedPermissions = permissionDeniedList.toArray(new String[permissionDeniedList.size()]);
            ActivityCompat.requestPermissions(this, deniedPermissions, REQUEST_CODE_PERMISSION_LOCATION);
        }

        // 检查存储权限（Android 6.0+）
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            checkStoragePermissions();
        }
    }

    private void checkStoragePermissions() {
        String[] storagePermissions = {Manifest.permission.WRITE_EXTERNAL_STORAGE};
        List<String> permissionDeniedList = new ArrayList<>();
        for (String permission : storagePermissions) {
            int permissionCheck = ContextCompat.checkSelfPermission(this, permission);
            if (permissionCheck != PackageManager.PERMISSION_GRANTED) {
                permissionDeniedList.add(permission);
            }
        }
        if (!permissionDeniedList.isEmpty()) {
            String[] deniedPermissions = permissionDeniedList.toArray(new String[permissionDeniedList.size()]);
            ActivityCompat.requestPermissions(this, deniedPermissions, REQUEST_CODE_PERMISSION_STORAGE);
        }
    }

    private void onPermissionGranted(String permission) {
        switch (permission) {
            case Manifest.permission.ACCESS_FINE_LOCATION:
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !checkGPSIsOpen()) {
                    new AlertDialog.Builder(this)
                            .setTitle(R.string.notifyTitle)
                            .setMessage(R.string.gpsNotifyMsg)
                            .setNegativeButton(R.string.cancel,
                                    new DialogInterface.OnClickListener() {
                                        @Override
                                        public void onClick(DialogInterface dialog, int which) {
                                            finish();
                                        }
                                    })
                            .setPositiveButton(R.string.setting,
                                    new DialogInterface.OnClickListener() {
                                        @Override
                                        public void onClick(DialogInterface dialog, int which) {
                                            Intent intent = new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS);
                                            startActivityForResult(intent, REQUEST_CODE_OPEN_GPS);
                                        }
                                    })

                            .setCancelable(false)
                            .show();
                } else {
                    setScanRule();
                    startScan();
                }
                break;
        }
    }
    
    /**
     * 检查是否应该启用设备过滤
     * @return 是否启用过滤
     */
    private boolean shouldFilterDevices() {
        // 暂时禁用过滤，先确保能扫描到设备
        return false;
    }

    private boolean checkGPSIsOpen() {
        LocationManager locationManager = (LocationManager) this.getSystemService(Context.LOCATION_SERVICE);
        if (locationManager == null)
            return false;
        return locationManager.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_CODE_OPEN_GPS) {
            if (checkGPSIsOpen()) {
                setScanRule();
                startScan();
            }
        }
    }

    private String requirePersonNameForBatch() {
        String name = filePrefix != null ? filePrefix.trim() : "";
        if (TextUtils.isEmpty(name) && et_file_prefix != null) {
            name = et_file_prefix.getText() != null ? et_file_prefix.getText().toString().trim() : "";
        }
        if (TextUtils.isEmpty(name)) {
            Toast.makeText(this, "请先在「姓名(必填)」中输入姓名", Toast.LENGTH_SHORT).show();
            return null;
        }
        return name;
    }

    private void connectAllDevices() {
        if (mDeviceAdapter == null) {
            Toast.makeText(this, "设备列表为空", Toast.LENGTH_SHORT).show();
            return;
        }
        final String person = requirePersonNameForBatch();
        if (person == null) {
            return;
        }

        List<BleDevice> allDevices = new ArrayList<>();
        for (int i = 0; i < mDeviceAdapter.getCount(); i++) {
            BleDevice device = mDeviceAdapter.getItem(i);
            if (device == null || BleManager.getInstance().isConnected(device)) {
                continue;
            }
            if (!isImuEcgPpgPrefix(device.getName())) {
                continue;
            }
            ServiceListFragment.clearNotifyStatus(device);
            CharacteristicOperationFragment.clearNotifyStatus(device);
            allDevices.add(device);
        }

        if (allDevices.isEmpty()) {
            Toast.makeText(this, "没有可连接的 IMU/ECG/PPG 设备", Toast.LENGTH_SHORT).show();
            return;
        }

        for (int i = 0; i < allDevices.size(); i++) {
            final BleDevice device = allDevices.get(i);
            final int index = i;
            mainHandler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    connect(device, person);
                }
            }, index * 1000L);
            Toast.makeText(this, "将连接: " + device.getName(), Toast.LENGTH_SHORT).show();
        }
    }

    private void resetAllSensorDevices() {
        List<BleDevice> connectedDevices = BleManager.getInstance().getAllConnectedDevice();
        if (connectedDevices == null || connectedDevices.isEmpty()) {
            Toast.makeText(this, "没有已连接的设备", Toast.LENGTH_SHORT).show();
            return;
        }
        int n = 0;
        for (BleDevice device : connectedDevices) {
            if (ServiceListFragment.isNusSensorDevice(device)) {
                ServiceListFragment.writeNusAsciiWithLog(this, device, "reset", null);
                n++;
            }
        }
        if (n > 0) {
            Toast.makeText(this, "已向 " + n + " 个设备发送 reset", Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, "没有 IMU/ECG/PPG 设备可重设", Toast.LENGTH_SHORT).show();
        }
    }

    private void startCollectionAll() {
        final String person = requirePersonNameForBatch();
        if (person == null) {
            return;
        }
        List<BleDevice> connectedDevices = BleManager.getInstance().getAllConnectedDevice();
        if (connectedDevices == null || connectedDevices.isEmpty()) {
            Toast.makeText(this, "没有已连接的设备", Toast.LENGTH_SHORT).show();
            return;
        }
        final String seven = person.length() <= 7 ? person : person.substring(0, 7);
        int n = 0;
        for (final BleDevice device : connectedDevices) {
            if (!ServiceListFragment.isNusSensorDevice(device)) {
                continue;
            }
            n++;
            ServiceListFragment.writeNusAsciiWithLog(this, device, "start", new BleWriteCallback() {
                @Override
                public void onWriteSuccess(int current, int total, byte[] justWrite) {
                    mainHandler.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                Thread.sleep(1000);
                            } catch (InterruptedException e) {
                                throw new RuntimeException(e);
                            }
                            ServiceListFragment.writeNusAsciiWithLog(MainActivity.this, device, seven, null);
                        }
                    }, 150);
                }

                @Override
                public void onWriteFailure(com.clj.fastble.exception.BleException exception) {
                    FileUtils.appendSessionLog(device.getMac(), "[事件] start 发送失败，跳过姓名前缀: " + exception);
                }
            });
        }
        if (n > 0) {
            Toast.makeText(this, "已向 " + n + " 个设备发送 start + \"" + seven + "\"", Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, "没有 IMU/ECG/PPG 设备", Toast.LENGTH_SHORT).show();
        }
    }

    private void disconnectAllDevices() {
        List<BleDevice> connectedDevices = BleManager.getInstance().getAllConnectedDevice();
        if (connectedDevices == null || connectedDevices.isEmpty()) {
            Toast.makeText(this, "没有已连接的设备", Toast.LENGTH_SHORT).show();
            return;
        }

        final List<BleDevice> snapshot = new ArrayList<>(connectedDevices);
        disconnectAllSendStopThenDisconnect(snapshot, 0);
    }

    private void disconnectAllSendStopThenDisconnect(final List<BleDevice> devices, final int index) {
        if (index >= devices.size()) {
            for (BleDevice d : devices) {
                ServiceListFragment.stopCollectionForDevice(MainActivity.this, d, false);
                BleManager.getInstance().disconnect(d);
            }
            Toast.makeText(this, "已发送 stop 并断开 " + devices.size() + " 个设备", Toast.LENGTH_SHORT).show();
            return;
        }
        final BleDevice d = devices.get(index);
        if (!ServiceListFragment.isNusSensorDevice(d)) {
            disconnectAllSendStopThenDisconnect(devices, index + 1);
            return;
        }
        ServiceListFragment.writeNusAsciiWithLog(this, d, "stop", new BleWriteCallback() {
            @Override
            public void onWriteSuccess(int current, int total, byte[] justWrite) {
                mainHandler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        disconnectAllSendStopThenDisconnect(devices, index + 1);
                    }
                }, 80);
            }

            @Override
            public void onWriteFailure(com.clj.fastble.exception.BleException exception) {
                mainHandler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        disconnectAllSendStopThenDisconnect(devices, index + 1);
                    }
                }, 80);
            }
        });
    }

}