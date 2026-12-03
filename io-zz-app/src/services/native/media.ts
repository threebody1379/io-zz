import * as ImagePicker from 'expo-image-picker';

export type ImageSource = 'camera' | 'library';

export async function pickImage(source: ImageSource): Promise<string | null> {
  const permission =
    source === 'camera'
      ? await ImagePicker.requestCameraPermissionsAsync()
      : await ImagePicker.requestMediaLibraryPermissionsAsync();

  if (!permission.granted) {
    return null;
  }

  const options = {
    mediaTypes: 'images' as const,
    allowsEditing: false,
    quality: 0.8,
  };

  const result =
    source === 'camera'
      ? await ImagePicker.launchCameraAsync(options)
      : await ImagePicker.launchImageLibraryAsync(options);

  if (result.canceled) {
    return null;
  }

  return result.assets[0]?.uri ?? null;
}
