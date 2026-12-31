import * as Device from 'expo-device';

export type FormFactor = 'phone' | 'tablet' | 'desktop' | 'unknown';

export interface DeviceInfo {
  brand: string;
  model: string;
  os: string;
  formFactor: FormFactor;
}

export function getDeviceInfo(): DeviceInfo {
  const type = Device.deviceType;

  let formFactor: FormFactor = 'unknown';
  if (type === Device.DeviceType.PHONE) formFactor = 'phone';
  if (type === Device.DeviceType.TABLET) formFactor = 'tablet';
  if (type === Device.DeviceType.DESKTOP) formFactor = 'desktop';

  return {
    brand: Device.brand ?? 'unknown',
    model: Device.modelName ?? 'unknown',
    os: Device.osName ? `${Device.osName} ${Device.osVersion ?? ''}`.trim() : 'unknown',
    formFactor,
  };
}
