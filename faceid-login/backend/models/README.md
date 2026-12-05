Los modelos ONNX se descargan automáticamente (con verificación SHA-256) la primera vez:

- `face_detection_yunet_2023mar.onnx` — detector YuNet (OpenCV Zoo, MIT)
- `face_recognition_sface_2021dec.onnx` — reconocimiento SFace (OpenCV Zoo, Apache-2.0)

Si tu red bloquea la descarga, bájalos manualmente desde
https://github.com/opencv/opencv_zoo (carpetas `models/face_detection_yunet` y
`models/face_recognition_sface`) y colócalos aquí.
