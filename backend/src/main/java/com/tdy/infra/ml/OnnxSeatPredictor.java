package com.tdy.infra.ml;

import java.util.List;

import com.tdy.domain.prediction.SeatPredictor;
import com.tdy.domain.prediction.dto.HourlySeat;
import com.tdy.domain.prediction.dto.PredictionInput;
import com.tdy.domain.prediction.dto.PredictionResult;

/**
 * [자리표시자] ONNX 학습 모델용 좌석 예측기 (FR-05). 아직 @Component 가 아니며 onnxruntime 의존성도 없다.
 *
 * 실제 모델로 교체하는 순서:
 *  1. Python 에서 학습한 모델을 ONNX 로 내보낸다 (예: skl2onnx, torch.onnx.export).
 *     입력 피처 순서는 resources/ml/feature_spec.json 과 같아야 한다.
 *  2. pom.xml 에 의존성 추가:
 *       <dependency><groupId>com.microsoft.onnxruntime</groupId><artifactId>onnxruntime</artifactId><version>1.17.x</version></dependency>
 *  3. 모델 파일을 resources/ml/seat_model.onnx 로 두고, 이 클래스에서
 *       OrtEnvironment env = OrtEnvironment.getEnvironment();
 *       OrtSession session = env.createSession(bytes, new OrtSession.SessionOptions());
 *     로 세션을 만든 뒤 predict() 에서 float[][] 텐서를 만들어 session.run() 한다.
 *  4. DummySeatPredictor 의 @Component 를 빼고 이 클래스에 @Component 를 붙인다 (또는 @Primary / 프로필로 전환).
 *     PredictionService 는 SeatPredictor 인터페이스만 보므로 다른 코드는 바꿀 필요가 없다.
 *  5. model_meta.json 의 modelVersion 을 갱신하면 /api/health 의 modelVersion 에 반영된다.
 */
public class OnnxSeatPredictor implements SeatPredictor {

    @Override
    public PredictionResult predict(PredictionInput in) {
        throw new UnsupportedOperationException("ONNX 모델이 아직 연결되지 않았습니다. 클래스 주석을 참고하세요.");
    }

    @Override
    public List<HourlySeat> hourly(String routeId, String stopId) {
        throw new UnsupportedOperationException("ONNX 모델이 아직 연결되지 않았습니다.");
    }

    @Override
    public String modelVersion() {
        return "onnx-not-configured";
    }
}
