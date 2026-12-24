// SameFace v1.1 — ตัวช่วย (โมเดล) ที่โหลดจาก Hugging Face ตรงเข้าเบราว์เซอร์ครั้งเดียว แล้วเก็บไว้ในเครื่อง
// ล็อกรุ่นไฟล์ + ตรวจลายเซ็น (sha256) ทุกครั้งที่โหลด · มีที่สำรองเผื่อที่แรกล่ม
const HF = 'https://huggingface.co/', OP = HF + 'openpixels-app/browser-models/resolve/ec1d34d7c217d83d825ccaa653a17d6c0dd8339b/';
export const CACHE = 'sameface-models';
export const MODELS = {
  yunet: [{ size: 232589, sha: '8f2383e4dd3cfbb4553ea8718107fc0423210dc964f9f4280604804ed2552fa4', url: OP + 'face_detection_yunet_2023mar.onnx' },
    { size: 232589, sha: '8f2383e4dd3cfbb4553ea8718107fc0423210dc964f9f4280604804ed2552fa4', url: HF + 'cgb/photo-restore-onnx/resolve/421cc75cdde9132dd42f444d01e5e3143902eab1/yunet_2023mar.onnx' }],
  scratch: [{ size: 75378775, sha: '842a7bb191664c3746a635f5a0b9734098d2558712d047e902ef8d39abb96541', url: HF + 'Saimon8420/old-photo-scratch-detection-web/resolve/fdaf4799eaeb7f0ad50ea9e88ac86505486ce3be/scratch_detection_fp16w.onnx' },
    { size: 75378775, sha: '842a7bb191664c3746a635f5a0b9734098d2558712d047e902ef8d39abb96541', url: HF + 'visionnostic/old-photo-scratch-detection/resolve/b15fb73d7b09764ef7b1486398d09a360e808f8f/scratch_detection_fp16w.onnx' }],
  lama: [{ size: 106291403, sha: 'e631637d760e3fa708c059ebc304c66a4867f00ad0891cf4fc0849966a42ecab', url: HF + 'HiggityPiggity/lama-onnx-fp16/resolve/feb119a90ac45e7648aa5976559d481a5e9a4a48/lama_fp16w.onnx' },
    { size: 208044816, sha: '1faef5301d78db7dda502fe59966957ec4b79dd64e16f03ed96913c7a4eb68d6', url: HF + 'Carve/LaMa-ONNX/resolve/c3c0c9e468934d62e79c329e35d82dd09ff8c444/lama_fp32.onnx' }],
  gfpgan: [{ size: 170305678, sha: '008e67bccdcbdb611273f106dca6f88703cd02884b3ac35dbb8b3785c99a2831', url: OP + 'gfpgan_1.4_w16.onnx' },
    { size: 170298336, sha: 'fa5e29f295b9ca10794fb52a20fa78883b50edda1f81d105ad73fa00b085885c', url: HF + 'cgb/photo-restore-onnx/resolve/421cc75cdde9132dd42f444d01e5e3143902eab1/gfpgan_v1.4_fp16.onnx' }],
  esr: [{ size: 4866422, sha: 'b345bc59c38dbb78d871b5adf9519c475fe243c198f70cc9d0b97a464715d50b', url: OP + 'realesr_general_x4v3_dn50.onnx' }],
};
