package com.clj.blesample.operation;

import android.annotation.TargetApi;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattService;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.fragment.app.Fragment;

import com.clj.blesample.R;
import com.clj.fastble.BleManager;
import com.clj.fastble.callback.BleNotifyCallback;
import com.clj.fastble.callback.BleWriteCallback;
import com.clj.fastble.data.BleDevice;
import com.clj.fastble.exception.BleException;
import com.clj.fastble.utils.HexUtil;
import com.clj.blesample.utils.FileUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@TargetApi(Build.VERSION_CODES.JELLY_BEAN_MR2)
public class ServiceListFragment extends Fragment {

    private TextView txt_name, txt_mac;
    private Button btn_auto_operation;
    private Button btn_auto_collection;
    private Button btn_stop_collection;
    private ResultAdapter mResultAdapter;
    
    // 静态变量跟踪通知状态，防止退出页面时自动停止
    private static Map<String, Boolean> deviceNotifyStatus = new HashMap<>();
    
    /**
     * 获取当前设备的通知状态
     */
    private boolean isNotifyActive(BleDevice bleDevice) {
        String deviceKey = bleDevice.getMac();
        return deviceNotifyStatus.containsKey(deviceKey) && deviceNotifyStatus.get(deviceKey);
    }
    
    /**
     * 设置当前设备的通知状态
     */
    private void setNotifyActive(BleDevice bleDevice, boolean active) {
        String deviceKey = bleDevice.getMac();
        deviceNotifyStatus.put(deviceKey, active);
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View v = inflater.inflate(R.layout.fragment_service_list, null);
        initView(v);
        showData();
        return v;
    }

    private void initView(View v) {
        txt_name = (TextView) v.findViewById(R.id.txt_name);
        txt_mac = (TextView) v.findViewById(R.id.txt_mac);
        btn_auto_operation = (Button) v.findViewById(R.id.btn_auto_operation);
        btn_auto_collection = (Button) v.findViewById(R.id.btn_auto_collection);
        btn_stop_collection = (Button) v.findViewById(R.id.btn_stop_collection);

        mResultAdapter = new ResultAdapter(getActivity());
        ListView listView_device = (ListView) v.findViewById(R.id.list_service);
        listView_device.setAdapter(mResultAdapter);
        listView_device.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                BluetoothGattService service = mResultAdapter.getItem(position);
                ((OperationActivity) getActivity()).setBluetoothGattService(service);
                ((OperationActivity) getActivity()).changePage(1);
            }
        });

        // 设置自动操作按钮点击事件
        btn_auto_operation.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                performAutoConnectOperation();
            }
        });

        // 设置自动采集按钮点击事件
        btn_auto_collection.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                performAutoCollectionOperation();
            }
        });

        // 设置停止采集按钮点击事件
        btn_stop_collection.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                performStopCollectionOperation();
            }
        });
    }

    private void showData() {
        BleDevice bleDevice = ((OperationActivity) getActivity()).getBleDevice();
        String name = bleDevice.getName();
        String mac = bleDevice.getMac();
        BluetoothGatt gatt = BleManager.getInstance().getBluetoothGatt(bleDevice);

        txt_name.setText(String.valueOf(getActivity().getString(R.string.name) + name));
        txt_mac.setText(String.valueOf(getActivity().getString(R.string.mac) + mac));

        mResultAdapter.clear();
        for (BluetoothGattService service : gatt.getServices()) {
            mResultAdapter.addResult(service);
        }
        mResultAdapter.notifyDataSetChanged();
    }

    private class ResultAdapter extends BaseAdapter {

        private Context context;
        private final List<BluetoothGattService> bluetoothGattServices;

        ResultAdapter(Context context) {
            this.context = context;
            bluetoothGattServices = new ArrayList<>();
        }

        void addResult(BluetoothGattService service) {
            bluetoothGattServices.add(service);
        }

        void clear() {
            bluetoothGattServices.clear();
        }

        @Override
        public int getCount() {
            return bluetoothGattServices.size();
        }

        @Override
        public BluetoothGattService getItem(int position) {
            if (position > bluetoothGattServices.size())
                return null;
            return bluetoothGattServices.get(position);
        }

        @Override
        public long getItemId(int position) {
            return 0;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            ViewHolder holder;
            if (convertView != null) {
                holder = (ViewHolder) convertView.getTag();
            } else {
                convertView = View.inflate(context, R.layout.adapter_service, null);
                holder = new ViewHolder();
                convertView.setTag(holder);
                holder.txt_title = (TextView) convertView.findViewById(R.id.txt_title);
                holder.txt_uuid = (TextView) convertView.findViewById(R.id.txt_uuid);
                holder.txt_type = (TextView) convertView.findViewById(R.id.txt_type);
            }

            BluetoothGattService service = bluetoothGattServices.get(position);
            String uuid = service.getUuid().toString();

            holder.txt_title.setText(String.valueOf(getActivity().getString(R.string.service) + "(" + position + ")"));
            holder.txt_uuid.setText(uuid);
            holder.txt_type.setText(getActivity().getString(R.string.type));
            return convertView;
        }

        class ViewHolder {
            TextView txt_title;
            TextView txt_uuid;
            TextView txt_type;
        }
    }

    /**
     * 执行自动操作：查找UUID=0000ae30开头的服务，然后查找UUID=0000ae01开头的特征，写入HEX指令"29"
     */
    private void performAutoConnectOperation() {
        BleDevice bleDevice = ((OperationActivity) getActivity()).getBleDevice();
        if (bleDevice == null) {
            Toast.makeText(getActivity(), "设备未连接", Toast.LENGTH_SHORT).show();
            return;
        }

        // 获取GATT连接
        BluetoothGatt gatt = BleManager.getInstance().getBluetoothGatt(bleDevice);
        if (gatt == null) {
            Toast.makeText(getActivity(), "GATT连接不可用", Toast.LENGTH_SHORT).show();
            return;
        }

        String BleName = bleDevice.getName();

//        Toast.makeText(getActivity(), BleName, Toast.LENGTH_SHORT).show();

        if (BleName.toLowerCase().endsWith("3.11")) {
            // 查找UUID=0000ae30开头的服务
            BluetoothGattService targetService = null;
            for (BluetoothGattService service : gatt.getServices()) {
                String serviceUuid = service.getUuid().toString().toLowerCase();
                if (serviceUuid.startsWith("0000ae30")) {
                    targetService = service;
                    break;
                }
            }

            if (targetService == null) {
                Toast.makeText(getActivity(), "未找到UUID=0000ae30开头的服务", Toast.LENGTH_SHORT).show();
                return;
            }

//            Toast.makeText(getActivity(), "找到目标服务: " + targetService.getUuid().toString(), Toast.LENGTH_SHORT).show();

            // 在找到的服务中查找UUID=0000ae01开头的特征
            for (android.bluetooth.BluetoothGattCharacteristic characteristic : targetService.getCharacteristics()) {
                String characteristicUuid = characteristic.getUuid().toString().toLowerCase();
                if (characteristicUuid.startsWith("0000ae01")) {
                    // 找到目标特征，执行写入操作
                    // 先写入"29"
                    writeToCharacteristic(bleDevice, targetService.getUuid().toString(), characteristic.getUuid().toString(), "29");
//                    Toast.makeText(getActivity(), "写入29成功", Toast.LENGTH_SHORT).show();

                    // 再写入设置指令
                    writeToCharacteristic(bleDevice, targetService.getUuid().toString(), characteristic.getUuid().toString(), "1205ff000414010305ff0f");
                    Toast.makeText(getActivity(), "IMU 设置成功", Toast.LENGTH_SHORT).show();
                    return;
                }
            }

            Toast.makeText(getActivity(), "在服务中未找到UUID=0000ae01开头的特征", Toast.LENGTH_SHORT).show();
        }
        else {
            Toast.makeText(getActivity(), "设置成功", Toast.LENGTH_SHORT).show();
            return;
        }
    }

    /**
     * 向指定特征写入HEX指令"29"
     */
    private void writeToCharacteristic(BleDevice bleDevice, String serviceUuid, String characteristicUuid, String cmdString) {
        byte[] data = HexUtil.hexStringToBytes(cmdString);
        
        if (data == null) {
            Toast.makeText(getActivity(), "HEX数据转换失败", Toast.LENGTH_SHORT).show();
            return;
        }

        // 执行写入操作
        BleManager.getInstance().write(
                bleDevice,
                serviceUuid,
                characteristicUuid,
                data,
                new BleWriteCallback() {
                    @Override
                    public void onWriteSuccess(int current, int total, byte[] justWrite) {
                        if (getActivity() != null) {
                            getActivity().runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    
                                }
                            });
                        }
                    }

                    @Override
                    public void onWriteFailure(BleException exception) {
                        if (getActivity() != null) {
                            getActivity().runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    Toast.makeText(getActivity(), "写入失败: " + exception.toString(), Toast.LENGTH_SHORT).show();
                                }
                            });
                        }
                    }
                }
        );
    }

    private void performAutoCollectionOperation() {
        BleDevice bleDevice = ((OperationActivity) getActivity()).getBleDevice();
        String BleName = bleDevice.getName();
        if (bleDevice == null) {
            Toast.makeText(getActivity(), "设备未连接", Toast.LENGTH_SHORT).show();
            return;
        }

        // 检查通知状态
        if (isNotifyActive(bleDevice)) {
            Toast.makeText(getActivity(), "通知已在运行中", Toast.LENGTH_SHORT).show();
            return;
        }

        // 获取GATT连接
        BluetoothGatt gatt = BleManager.getInstance().getBluetoothGatt(bleDevice);
        if (gatt == null) {
            Toast.makeText(getActivity(), "GATT连接不可用", Toast.LENGTH_SHORT).show();
            return;
        }

        // 查找UUID=0000ae30开头的服务
        if (BleName.toLowerCase().endsWith("3.11")) {
            
            BluetoothGattService targetService = null;
            for (BluetoothGattService service : gatt.getServices()) {
                String serviceUuid = service.getUuid().toString().toLowerCase();
                if (serviceUuid.startsWith("0000ae30")) {
                    targetService = service;
                    break;
                }
            }

            if (targetService == null) {
                Toast.makeText(getActivity(), "未找到UUID=0000ae30开头的服务", Toast.LENGTH_SHORT).show();
                return;
            }

//            Toast.makeText(getActivity(), "找到目标服务: " + targetService.getUuid().toString(), Toast.LENGTH_SHORT).show();

            // 在找到的服务中查找UUID=0000ae02开头的特征
            for (android.bluetooth.BluetoothGattCharacteristic characteristic : targetService.getCharacteristics()) {
                String characteristicUuid = characteristic.getUuid().toString().toLowerCase();
                if (characteristicUuid.startsWith("0000ae02")) {
                    // 找到目标特征，开启通知
                    enableNotification(bleDevice, targetService.getUuid().toString(), characteristic.getUuid().toString());
                    return;
                }
            }

            Toast.makeText(getActivity(), "在服务中未找到UUID=0000ae02开头的特征", Toast.LENGTH_SHORT).show();
        }
        else if (BleName.toLowerCase().startsWith("ecg")) {

            BluetoothGattService targetService = null;
            for (BluetoothGattService service : gatt.getServices()) {
                String serviceUuid = service.getUuid().toString().toLowerCase();
                if (serviceUuid.startsWith("6e400001")) {
                    targetService = service;
                    break;
                }
            }

            if (targetService == null) {
                Toast.makeText(getActivity(), "未找到UUID=6e400001开头的服务", Toast.LENGTH_SHORT).show();
                return;
            }

//            Toast.makeText(getActivity(), "找到目标服务: " + targetService.getUuid().toString(), Toast.LENGTH_SHORT).show();

            // 在找到的服务中查找UUID=6e400003开头的特征
            for (android.bluetooth.BluetoothGattCharacteristic characteristic : targetService.getCharacteristics()) {
                String characteristicUuid = characteristic.getUuid().toString().toLowerCase();
                if (characteristicUuid.startsWith("6e400003")) {
                    // 找到目标特征，开启通知
                    enableNotification(bleDevice, targetService.getUuid().toString(), characteristic.getUuid().toString());
                    return;
                }
            }

            Toast.makeText(getActivity(), "在服务中未找到UUID=6e400003开头的特征", Toast.LENGTH_SHORT).show();
        }
        else if (BleName.toLowerCase().startsWith("ppg")) {
            // 查找UUID=0000ae30开头的服务
            BluetoothGattService targetService = null;
            for (BluetoothGattService service : gatt.getServices()) {
                String serviceUuid = service.getUuid().toString().toLowerCase();
                if (serviceUuid.startsWith("6e400001")) {
                    targetService = service;
                    break;
                }
            }

            if (targetService == null) {
                Toast.makeText(getActivity(), "未找到UUID=6e400001开头的服务", Toast.LENGTH_SHORT).show();
                return;
            }

//            Toast.makeText(getActivity(), "找到目标服务: " + targetService.getUuid().toString(), Toast.LENGTH_SHORT).show();

            // 在找到的服务中查找UUID=6e400003开头的特征
            for (android.bluetooth.BluetoothGattCharacteristic characteristic : targetService.getCharacteristics()) {
                String characteristicUuid = characteristic.getUuid().toString().toLowerCase();
                if (characteristicUuid.startsWith("6e400003")) {
                    // 找到目标特征，开启通知
                    enableNotification(bleDevice, targetService.getUuid().toString(), characteristic.getUuid().toString());
                    return;
                }
            }
            Toast.makeText(getActivity(), "在服务中未找到UUID=6e400003开头的特征", Toast.LENGTH_SHORT).show();
        }
        else if (BleName.toLowerCase().startsWith("imu")) {
            // 查找UUID=0000ae30开头的服务
            BluetoothGattService targetService = null;
            for (BluetoothGattService service : gatt.getServices()) {
                String serviceUuid = service.getUuid().toString().toLowerCase();
                if (serviceUuid.startsWith("6e400001")) {
                    targetService = service;
                    break;
                }
            }

            if (targetService == null) {
                Toast.makeText(getActivity(), "未找到UUID=6e400001开头的服务", Toast.LENGTH_SHORT).show();
                return;
            }

//            Toast.makeText(getActivity(), "找到目标服务: " + targetService.getUuid().toString(), Toast.LENGTH_SHORT).show();

            // 在找到的服务中查找UUID=6e400003开头的特征
            for (android.bluetooth.BluetoothGattCharacteristic characteristic : targetService.getCharacteristics()) {
                String characteristicUuid = characteristic.getUuid().toString().toLowerCase();
                if (characteristicUuid.startsWith("6e400003")) {
                    // 找到目标特征，开启通知
                    enableNotification(bleDevice, targetService.getUuid().toString(), characteristic.getUuid().toString());
                    return;
                }
            }
            Toast.makeText(getActivity(), "在服务中未找到UUID=6e400003开头的特征", Toast.LENGTH_SHORT).show();
        }
        else {
            Toast.makeText(getActivity(), "PPG 采集成功", Toast.LENGTH_SHORT).show();
            return;
        }
    }

    /**
     * 停止采集操作
     */
    private void performStopCollectionOperation() {
        BleDevice bleDevice = ((OperationActivity) getActivity()).getBleDevice();
        String BleName = bleDevice.getName();
        if (bleDevice == null) {
            Toast.makeText(getActivity(), "设备未连接", Toast.LENGTH_SHORT).show();
            return;
        }

        // 检查通知状态
        if (!isNotifyActive(bleDevice)) {
            Toast.makeText(getActivity(), "没有正在运行的采集任务", Toast.LENGTH_SHORT).show();
            return;
        }

        // 获取GATT连接
        BluetoothGatt gatt = BleManager.getInstance().getBluetoothGatt(bleDevice);
        if (gatt == null) {
            Toast.makeText(getActivity(), "GATT连接不可用", Toast.LENGTH_SHORT).show();
            return;
        }

        if (BleName.toLowerCase().endsWith("3.11")) {
        // 查找UUID=0000ae30开头的服务
            BluetoothGattService targetService = null;
            for (BluetoothGattService service : gatt.getServices()) {
                String serviceUuid = service.getUuid().toString().toLowerCase();
                if (serviceUuid.startsWith("0000ae30")) {
                    targetService = service;
                    break;
                }
            }

            if (targetService == null) {
                Toast.makeText(getActivity(), "未找到UUID=0000ae30开头的服务", Toast.LENGTH_SHORT).show();
                return;
            }

            // 在找到的服务中查找UUID=0000ae02开头的特征
            for (android.bluetooth.BluetoothGattCharacteristic characteristic : targetService.getCharacteristics()) {
                String characteristicUuid = characteristic.getUuid().toString().toLowerCase();
                if (characteristicUuid.startsWith("0000ae02")) {
                    // 找到目标特征，停止通知
                    stopNotification(bleDevice, targetService.getUuid().toString(), characteristic.getUuid().toString());
                    return;
                }
            }

            Toast.makeText(getActivity(), "在服务中未找到UUID=0000ae02开头的特征", Toast.LENGTH_SHORT).show();
        }
        else if (BleName.toLowerCase().startsWith("ecg")) {
            // 查找UUID=6e400001开头的服务
            BluetoothGattService targetService = null;
            for (BluetoothGattService service : gatt.getServices()) {
                String serviceUuid = service.getUuid().toString().toLowerCase();
                if (serviceUuid.startsWith("6e400001")) {
                    targetService = service;
                    break;
                }
            }

            if (targetService == null) {
                Toast.makeText(getActivity(), "未找到UUID=6e400001开头的服务", Toast.LENGTH_SHORT).show();
                return;
            }

//            Toast.makeText(getActivity(), "找到目标服务: " + targetService.getUuid().toString(), Toast.LENGTH_SHORT).show();

            // 在找到的服务中查找UUID=6e400003开头的特征
            for (android.bluetooth.BluetoothGattCharacteristic characteristic : targetService.getCharacteristics()) {
                String characteristicUuid = characteristic.getUuid().toString().toLowerCase();
                if (characteristicUuid.startsWith("6e400003")) {
                    // 找到目标特征，停止通知
                    stopNotification(bleDevice, targetService.getUuid().toString(), characteristic.getUuid().toString());
                    return;
                }
            }
            Toast.makeText(getActivity(), "在服务中未找到UUID=6e400003开头的特征", Toast.LENGTH_SHORT).show();
        }
        else if (BleName.toLowerCase().startsWith("ppg")) {
            // 查找UUID=6e400001开头的服务
            BluetoothGattService targetService = null;
            for (BluetoothGattService service : gatt.getServices()) {
                String serviceUuid = service.getUuid().toString().toLowerCase();
                if (serviceUuid.startsWith("6e400001")) {
                    targetService = service;
                    break;
                }
            }
            if (targetService == null) {
                Toast.makeText(getActivity(), "未找到UUID=6e400001开头的服务", Toast.LENGTH_SHORT).show();
                return;
            }

//            Toast.makeText(getActivity(), "找到目标服务: " + targetService.getUuid().toString(), Toast.LENGTH_SHORT).show();

            // 在找到的服务中查找UUID=6e400003开头的特征
            for (android.bluetooth.BluetoothGattCharacteristic characteristic : targetService.getCharacteristics()) {
                String characteristicUuid = characteristic.getUuid().toString().toLowerCase();
                if (characteristicUuid.startsWith("6e400003")) {
                    // 找到目标特征，停止通知
                    stopNotification(bleDevice, targetService.getUuid().toString(), characteristic.getUuid().toString());
                    return;
                }
            }
            Toast.makeText(getActivity(), "在服务中未找到UUID=6e400003开头的特征", Toast.LENGTH_SHORT).show();
        }
        else if (BleName.toLowerCase().startsWith("imu")) {
            // 查找UUID=6e400001开头的服务
            BluetoothGattService targetService = null;
            for (BluetoothGattService service : gatt.getServices()) {
                String serviceUuid = service.getUuid().toString().toLowerCase();
                if (serviceUuid.startsWith("6e400001")) {
                    targetService = service;
                    break;
                }
            }
            if (targetService == null) {
                Toast.makeText(getActivity(), "未找到UUID=6e400001开头的服务", Toast.LENGTH_SHORT).show();
                return;
            }

//            Toast.makeText(getActivity(), "找到目标服务: " + targetService.getUuid().toString(), Toast.LENGTH_SHORT).show();

            // 在找到的服务中查找UUID=6e400003开头的特征
            for (android.bluetooth.BluetoothGattCharacteristic characteristic : targetService.getCharacteristics()) {
                String characteristicUuid = characteristic.getUuid().toString().toLowerCase();
                if (characteristicUuid.startsWith("6e400003")) {
                    // 找到目标特征，停止通知
                    stopNotification(bleDevice, targetService.getUuid().toString(), characteristic.getUuid().toString());
                    return;
                }
            }
            Toast.makeText(getActivity(), "在服务中未找到UUID=6e400003开头的特征", Toast.LENGTH_SHORT).show();
        }
        else {
            Toast.makeText(getActivity(), "采集已停止", Toast.LENGTH_SHORT).show();
            return;
        }
    }

    /**
     * 开启通知功能并开始数据收集
     */
    private void enableNotification(BleDevice bleDevice, String serviceUuid, String characteristicUuid) {
        // 设置通知状态为活跃
        setNotifyActive(bleDevice, true);
        
        // 开始新的数据收集会话
        String sessionFile = FileUtils.startNewSession(getActivity(), bleDevice.getMac(), bleDevice.getName(), characteristicUuid);
        if (sessionFile != null) {
            android.util.Log.d("BLE_SESSION", "自动采集会话已开始: " + sessionFile);
//            Toast.makeText(getActivity(), "数据采集会话已开始，退出页面后继续运行: " + sessionFile, Toast.LENGTH_SHORT).show();
        }

        // 开启通知
        BleManager.getInstance().notify(
                bleDevice,
                serviceUuid,
                characteristicUuid,
                new BleNotifyCallback() {
                    @Override
                    public void onNotifySuccess() {
                        if (getActivity() != null) {
                            getActivity().runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    Toast.makeText(getActivity(), "通知开启成功，开始数据采集，退出页面后继续运行", Toast.LENGTH_SHORT).show();
                                }
                            });
                        }
                    }

                    @Override
                    public void onNotifyFailure(BleException exception) {
                        // 通知失败时重置状态
                        setNotifyActive(bleDevice, false);
                        if (getActivity() != null) {
                            getActivity().runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    Toast.makeText(getActivity(), "通知开启失败: " + exception.toString(), Toast.LENGTH_SHORT).show();
                                }
                            });
                        }
                    }

                    @Override
                    public void onCharacteristicChanged(byte[] data) {
                        // 检查通知状态，只有活跃状态才保存数据
                        if (!isNotifyActive(bleDevice)) {
                            return;
                        }
                        
                        // 保存接收到的数据
                        String hexData = HexUtil.formatHexString(data, true);
                        String deviceName = bleDevice.getName() != null ? bleDevice.getName() : bleDevice.getMac();
                        
                        android.util.Log.d("BLE_DATA", "自动采集收到数据: " + hexData + " 设备: " + deviceName);
                        android.util.Log.d("BLE_DEBUG", "当前通知状态 - isNotifyActive: " + isNotifyActive(bleDevice));
                        
                        try {
                            // 使用静态方式获取Context，避免getActivity()崩溃
                            if (com.clj.blesample.MainActivity.getAppContext() != null) {
                                FileUtils.saveDataToFile(
                                    com.clj.blesample.MainActivity.getAppContext(), 
                                    hexData, 
                                    deviceName, 
                                    characteristicUuid,
                                    bleDevice.getMac()
                                );
                                android.util.Log.d("BLE_DATA", "自动采集数据已保存到文件");
                            } else {
                                android.util.Log.e("BLE_DATA", "无法获取Application Context");
                            }
                        } catch (Exception e) {
                            android.util.Log.e("BLE_DATA", "保存数据时出错: " + e.getMessage());
                        }
                    }
                }
        );
    }

    /**
     * 停止通知功能并结束数据收集
     */
    private void stopNotification(BleDevice bleDevice, String serviceUuid, String characteristicUuid) {
        // 设置通知状态为非活跃
        setNotifyActive(bleDevice, false);
        
        // 结束当前数据收集会话
        String endedFile = FileUtils.endCurrentSession(bleDevice.getMac());
        if (endedFile != null) {
            android.util.Log.d("BLE_SESSION", "自动采集会话已结束: " + endedFile);
//            Toast.makeText(getActivity(), "数据采集会话已结束: " + endedFile, Toast.LENGTH_SHORT).show();
        }

        // 停止通知
        BleManager.getInstance().stopNotify(bleDevice, serviceUuid, characteristicUuid);
        
        Toast.makeText(getActivity(), "采集已停止", Toast.LENGTH_SHORT).show();
        android.util.Log.d("BLE_NOTIFY", "通知已停止，设备: " + bleDevice.getMac());
    }
    
    

}
