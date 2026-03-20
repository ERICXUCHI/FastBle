package com.clj.blesample.operation;

import android.annotation.TargetApi;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCharacteristic;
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
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import android.text.TextUtils;

import androidx.fragment.app.Fragment;

import com.clj.blesample.R;
import com.clj.fastble.BleManager;
import com.clj.fastble.callback.BleNotifyCallback;
import com.clj.fastble.callback.BleWriteCallback;
import com.clj.fastble.data.BleDevice;
import com.clj.fastble.exception.BleException;
import com.clj.fastble.utils.HexUtil;
import com.clj.blesample.utils.FileUtils;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@TargetApi(Build.VERSION_CODES.JELLY_BEAN_MR2)
public class ServiceListFragment extends Fragment {

    private TextView txt_name, txt_mac;
    private Button btn_reset;
    private Button btn_start;
    private Button btn_stop;
    private EditText et_custom_command;
    private Button btn_send;
    private ResultAdapter mResultAdapter;

    private static final Map<String, Boolean> deviceNotifyStatus = new HashMap<>();

    public static boolean isNotifyActive(BleDevice bleDevice) {
        if (bleDevice == null) {
            return false;
        }
        String deviceKey = bleDevice.getMac();
        return deviceNotifyStatus.containsKey(deviceKey) && deviceNotifyStatus.get(deviceKey);
    }

    private static void setNotifyActive(BleDevice bleDevice, boolean active) {
        String deviceKey = bleDevice.getMac();
        deviceNotifyStatus.put(deviceKey, active);
    }

    public static void clearNotifyStatus(BleDevice bleDevice) {
        if (bleDevice != null) {
            deviceNotifyStatus.remove(bleDevice.getMac());
            android.util.Log.d("ServiceListFragment", "已清除设备通知状态: " + bleDevice.getMac());
        }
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
        btn_reset = (Button) v.findViewById(R.id.btn_reset);
        btn_start = (Button) v.findViewById(R.id.btn_start);
        btn_stop = (Button) v.findViewById(R.id.btn_stop);
        et_custom_command = (EditText) v.findViewById(R.id.et_custom_command);
        btn_send = (Button) v.findViewById(R.id.btn_send);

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

        btn_reset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                writeEcgCommand("reset");
            }
        });

        btn_start.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                writeEcgCommand("start");
            }
        });

        btn_send.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (et_custom_command == null || getActivity() == null) {
                    return;
                }
                String text = et_custom_command.getText() != null
                        ? et_custom_command.getText().toString().trim() : "";
                if (TextUtils.isEmpty(text)) {
                    Toast.makeText(getActivity(), "请输入要发送的内容", Toast.LENGTH_SHORT).show();
                    return;
                }
                writeEcgCommand(text);
            }
        });

        btn_stop.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                writeEcgCommand("stop", new Runnable() {
                    @Override
                    public void run() {
                        performStopCollectionOperation();
                    }
                });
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
        if (gatt != null) {
            for (BluetoothGattService service : gatt.getServices()) {
                mResultAdapter.addResult(service);
            }
        }
        mResultAdapter.notifyDataSetChanged();

        if (gatt != null && isEcgDevice(bleDevice) && !isNotifyActive(bleDevice)) {
            BluetoothGattService nusService = findService(gatt, "6e400001");
            if (nusService != null) {
                BluetoothGattCharacteristic notifyCh = findCharacteristic(nusService, "6e400003");
                if (notifyCh != null) {
                    enableNotification(bleDevice, nusService.getUuid().toString(), notifyCh.getUuid().toString());
                }
            }
        }
    }

    private static boolean isEcgDevice(BleDevice bleDevice) {
        String n = bleDevice != null ? bleDevice.getName() : null;
        return n != null && n.toLowerCase().contains("ecg");
    }

    private static final String ECG_CMD_LINE_ENDING = "\r\n";

    private void writeEcgCommand(String ascii) {
        writeEcgCommand(ascii, null);
    }

    private void writeEcgCommand(final String ascii, final Runnable onWriteSuccessUi) {
        if (getActivity() == null) {
            return;
        }
        BleDevice bleDevice = ((OperationActivity) getActivity()).getBleDevice();
        if (bleDevice == null) {
            Toast.makeText(getActivity(), "设备未连接", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!isEcgDevice(bleDevice)) {
            Toast.makeText(getActivity(), "非 ECG 设备", Toast.LENGTH_SHORT).show();
            return;
        }
        BluetoothGatt gatt = BleManager.getInstance().getBluetoothGatt(bleDevice);
        if (gatt == null) {
            Toast.makeText(getActivity(), "GATT连接不可用", Toast.LENGTH_SHORT).show();
            return;
        }
        BluetoothGattService service = findService(gatt, "6e400001");
        if (service == null) {
            Toast.makeText(getActivity(), "未找到UUID=6e400001开头的服务", Toast.LENGTH_SHORT).show();
            return;
        }
        BluetoothGattCharacteristic writeCh = findCharacteristic(service, "6e400002");
        if (writeCh == null) {
            Toast.makeText(getActivity(), "未找到可写特征 6e400002", Toast.LENGTH_SHORT).show();
            return;
        }
        int props = writeCh.getProperties();
        if ((props & BluetoothGattCharacteristic.PROPERTY_WRITE) == 0
                && (props & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) == 0) {
            Toast.makeText(getActivity(), "特征不可写", Toast.LENGTH_SHORT).show();
            return;
        }
        final String serviceUuid = service.getUuid().toString();
        final String charUuid = writeCh.getUuid().toString();
        byte[] data = (ascii + ECG_CMD_LINE_ENDING).getBytes(Charset.forName("UTF-8"));
        BleManager.getInstance().write(
                bleDevice,
                serviceUuid,
                charUuid,
                data,
                new BleWriteCallback() {
                    @Override
                    public void onWriteSuccess(int current, int total, byte[] justWrite) {
                        if (getActivity() == null) {
                            return;
                        }
                        getActivity().runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                if (onWriteSuccessUi != null) {
                                    onWriteSuccessUi.run();
                                }
                            }
                        });
                    }

                    @Override
                    public void onWriteFailure(BleException exception) {
                        if (getActivity() == null) {
                            return;
                        }
                        getActivity().runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                Toast.makeText(getActivity(), "写入失败: " + exception.toString(), Toast.LENGTH_SHORT).show();
                            }
                        });
                    }
                });
    }

    private static BluetoothGattService findService(BluetoothGatt gatt, String prefix) {
        for (BluetoothGattService service : gatt.getServices()) {
            String serviceUuid = service.getUuid().toString().toLowerCase();
            if (serviceUuid.startsWith(prefix)) {
                return service;
            }
        }
        return null;
    }

    private static BluetoothGattCharacteristic findCharacteristic(BluetoothGattService service, String prefix) {
        for (BluetoothGattCharacteristic characteristic : service.getCharacteristics()) {
            String uuid = characteristic.getUuid().toString().toLowerCase();
            if (uuid.startsWith(prefix)) {
                return characteristic;
            }
        }
        return null;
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

    private void enableNotification(BleDevice bleDevice, String serviceUuid, String characteristicUuid) {
        startBleDataCollection(getActivity(), bleDevice, serviceUuid, characteristicUuid);
    }

    private void stopNotification(BleDevice bleDevice, String serviceUuid, String characteristicUuid) {
        stopBleDataCollection(getActivity(), bleDevice, serviceUuid, characteristicUuid);
    }

    private static void startBleDataCollection(final Context context, final BleDevice bleDevice,
                                               String serviceUuid, final String characteristicUuid) {
        if (context == null || bleDevice == null) {
            return;
        }
        setNotifyActive(bleDevice, true);

        String sessionFile = FileUtils.startNewSession(context, bleDevice.getMac(), bleDevice.getName(), characteristicUuid);
        if (sessionFile != null) {
            android.util.Log.d("BLE_SESSION", "自动采集会话已开始: " + sessionFile);
        }

        BleManager.getInstance().notify(
                bleDevice,
                serviceUuid,
                characteristicUuid,
                new BleNotifyCallback() {
                    @Override
                    public void onNotifySuccess() {
                        android.util.Log.d("BLE_SESSION", "通知开启成功");
                        if (context instanceof android.app.Activity) {
                            ((android.app.Activity) context).runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    Toast.makeText(context, "通知开启成功，开始数据采集，退出页面后继续运行", Toast.LENGTH_SHORT).show();
                                }
                            });
                        }
                    }

                    @Override
                    public void onNotifyFailure(BleException exception) {
                        setNotifyActive(bleDevice, false);
                        if (context instanceof android.app.Activity) {
                            ((android.app.Activity) context).runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    Toast.makeText(context, "通知开启失败: " + exception.toString(), Toast.LENGTH_SHORT).show();
                                }
                            });
                        }
                    }

                    @Override
                    public void onCharacteristicChanged(byte[] data) {
                        if (!isNotifyActive(bleDevice)) {
                            return;
                        }
                        String hexData = HexUtil.formatHexString(data, true);
                        String deviceName = bleDevice.getName() != null ? bleDevice.getName() : bleDevice.getMac();
                        android.util.Log.d("BLE_DATA", "自动采集收到数据: " + hexData + " 设备: " + deviceName);
                        try {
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

    private static void stopBleDataCollection(Context context, BleDevice bleDevice,
                                              String serviceUuid, String characteristicUuid) {
        if (bleDevice == null) {
            return;
        }
        setNotifyActive(bleDevice, false);
        String endedFile = FileUtils.endCurrentSession(bleDevice.getMac());
        if (endedFile != null) {
            android.util.Log.d("BLE_SESSION", "自动采集会话已结束: " + endedFile);
        }
        BleManager.getInstance().stopNotify(bleDevice, serviceUuid, characteristicUuid);
        if (context != null) {
            Toast.makeText(context, "采集已停止", Toast.LENGTH_SHORT).show();
        }
        android.util.Log.d("BLE_NOTIFY", "通知已停止，设备: " + bleDevice.getMac());
    }

    public static boolean startCollectionForDevice(Context context, BleDevice bleDevice) {
        if (context == null || bleDevice == null) {
            return false;
        }
        if (isNotifyActive(bleDevice)) {
            android.util.Log.d("ServiceListFragment", "设备 " + bleDevice.getMac() + " 通知已在运行中");
            return false;
        }
        BluetoothGatt gatt = BleManager.getInstance().getBluetoothGatt(bleDevice);
        if (gatt == null) {
            android.util.Log.e("ServiceListFragment", "设备 " + bleDevice.getMac() + " GATT连接不可用");
            return false;
        }
        String bleName = bleDevice.getName() != null ? bleDevice.getName() : "";
        if (bleName.toLowerCase().endsWith("3.11")) {
            BluetoothGattService targetService = findService(gatt, "0000ae30");
            if (targetService == null) {
                android.util.Log.e("ServiceListFragment", "设备 " + bleDevice.getMac() + " 未找到UUID=0000ae30开头的服务");
                return false;
            }
            BluetoothGattCharacteristic targetCharacteristic = findCharacteristic(targetService, "0000ae02");
            if (targetCharacteristic == null) {
                android.util.Log.e("ServiceListFragment", "设备 " + bleDevice.getMac() + " 在服务中未找到UUID=0000ae02开头的特征");
                return false;
            }
            startBleDataCollection(context, bleDevice,
                    targetService.getUuid().toString(),
                    targetCharacteristic.getUuid().toString());
            return true;
        } else if (bleName.toLowerCase().contains("ecg")
                || bleName.toLowerCase().startsWith("ppg")
                || bleName.toLowerCase().startsWith("imu")) {
            BluetoothGattService targetService = findService(gatt, "6e400001");
            if (targetService == null) {
                android.util.Log.e("ServiceListFragment", "设备 " + bleDevice.getMac() + " 未找到UUID=6e400001开头的服务");
                return false;
            }
            BluetoothGattCharacteristic targetCharacteristic = findCharacteristic(targetService, "6e400003");
            if (targetCharacteristic == null) {
                android.util.Log.e("ServiceListFragment", "设备 " + bleDevice.getMac() + " 在服务中未找到UUID=6e400003开头的特征");
                return false;
            }
            startBleDataCollection(context, bleDevice,
                    targetService.getUuid().toString(),
                    targetCharacteristic.getUuid().toString());
            return true;
        }
        android.util.Log.w("ServiceListFragment", "设备 " + bleDevice.getMac() + " 不支持自动采集");
        return false;
    }

    public static boolean stopCollectionForDevice(Context context, BleDevice bleDevice, boolean showToastWhenIdle) {
        if (bleDevice == null) {
            return false;
        }
        String bleName = bleDevice.getName() != null ? bleDevice.getName() : "";
        if (!isNotifyActive(bleDevice)) {
            if (showToastWhenIdle && context != null) {
                Toast.makeText(context, "没有正在运行的采集任务", Toast.LENGTH_SHORT).show();
            }
            return false;
        }
        BluetoothGatt gatt = BleManager.getInstance().getBluetoothGatt(bleDevice);
        if (gatt == null) {
            setNotifyActive(bleDevice, false);
            FileUtils.endCurrentSession(bleDevice.getMac());
            if (showToastWhenIdle && context != null) {
                Toast.makeText(context, "设备已断开，已清除采集状态", Toast.LENGTH_SHORT).show();
            }
            return false;
        }
        if (bleName.toLowerCase().endsWith("3.11")) {
            BluetoothGattService targetService = findService(gatt, "0000ae30");
            if (targetService == null) {
                if (context != null) {
                    Toast.makeText(context, "未找到UUID=0000ae30开头的服务", Toast.LENGTH_SHORT).show();
                }
                return false;
            }
            BluetoothGattCharacteristic targetCharacteristic = findCharacteristic(targetService, "0000ae02");
            if (targetCharacteristic == null) {
                if (context != null) {
                    Toast.makeText(context, "在服务中未找到UUID=0000ae02开头的特征", Toast.LENGTH_SHORT).show();
                }
                return false;
            }
            stopBleDataCollection(context, bleDevice,
                    targetService.getUuid().toString(),
                    targetCharacteristic.getUuid().toString());
            return true;
        } else if (bleName.toLowerCase().contains("ecg")
                || bleName.toLowerCase().startsWith("ppg")
                || bleName.toLowerCase().startsWith("imu")) {
            BluetoothGattService targetService = findService(gatt, "6e400001");
            if (targetService == null) {
                if (context != null) {
                    Toast.makeText(context, "未找到UUID=6e400001开头的服务", Toast.LENGTH_SHORT).show();
                }
                return false;
            }
            BluetoothGattCharacteristic targetCharacteristic = findCharacteristic(targetService, "6e400003");
            if (targetCharacteristic == null) {
                if (context != null) {
                    Toast.makeText(context, "在服务中未找到UUID=6e400003开头的特征", Toast.LENGTH_SHORT).show();
                }
                return false;
            }
            stopBleDataCollection(context, bleDevice,
                    targetService.getUuid().toString(),
                    targetCharacteristic.getUuid().toString());
            return true;
        }
        return true;
    }
}
