package IZIon24API;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import org.testng.Assert;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;

public class testAPI {
	// ======================= ĐỌC CẤU HÌNH =======================
		/** Ưu tiên -Dkey, sau đó biến môi trường KEY_SNAKE_CASE, cuối cùng là default. */
		private static String cfg(String key, String def) {
			String v = System.getProperty(key);
			if (v == null || v.isBlank()) {
				v = System.getenv(key.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toUpperCase());
			}
			return (v == null || v.isBlank()) ? def : v;
		}

		/** Giá trị bắt buộc (secret...): thiếu thì fail ngay với thông báo rõ ràng. */
		private static String required(String key) {
			String v = cfg(key, null);
			if (v == null) {
				throw new IllegalStateException("Thiếu cấu hình bắt buộc '" + key
						+ "'. Truyền -D" + key + "=... hoặc đặt biến môi trường "
						+ key.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toUpperCase());
			}
			return v;
		}

		// ======================= MÔI TRƯỜNG =======================
		private static final Map<String, String> ENVS = Map.of(
				"SIT", "https://api.dev2.izion24.com.vn",
				"PREPROD", "https://api.preprod.izion24.com.vn",
				"UAT", "https://api.uat2.izion24.com.vn");

		private static final String ACCEPT = "application/json, text/plain, */*";
		private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

		private final String env = cfg("env", "UAT").toUpperCase();
		private final String baseUrl = Objects.requireNonNull(ENVS.get(env), "env không hợp lệ: " + env);
		private final String ebaoUrl = cfg("ebaoUrl", "https://sandbox-sg.insuremo.com");

		// ======================= SECRET / ĐỊNH DANH (bắt buộc truyền từ ngoài) =======================
		private final String secretKey = required("secretKey");
		private final String ebtUsername = required("ebtUsername");
		private final String ebtPassword = required("ebtPassword");
		private final String appCheckToken = required("appCheckToken");   // Firebase token, hết hạn nhanh
		private final String deviceToken = required("deviceToken");
		private final String phone = required("phone");
		private final String mpin = required("mpin");

		private final String deviceId = cfg("deviceId", UUID.randomUUID().toString().toUpperCase());
		private final String appVersion = cfg("appVersion", "0.0.784");
		private final String uaPrefix = "Izion24UAT/ios-0.0.787.787-" + deviceId + "-iPhone14,2-";

		// ======================= DỮ LIỆU SẢN PHẨM =======================
		private String carrierId = cfg("carrierId", "BMI");
		private String productId = cfg("productId", "30002");
		private String planId = cfg("planId", "30002012");
		private String insurerKey = carrierId;
		private String tenor = cfg("tenor", "12");

		// ======================= DỮ LIỆU KHÁCH HÀNG (sinh tự động, ghi đè được bằng -D) =======================
		private static final String RELATION_SELF = "1";
		private static final String RELATION_SELF_LANG = "{\"lang\":{\"en\":{\"text\":\"Myself\",\"sysText\":\"\",\"subText\":\"\"},"
				+ "\"vi\":{\"text\":\"Bản thân\",\"sysText\":\"\",\"subText\":\"\"}}}";

		private final String gender = cfg("gender", "M");                       // M = Nam, F = Nữ
		private final int age = Integer.parseInt(cfg("age", "30"));             // tuổi người được BH (>= 18)
		private final LocalDate today = LocalDate.now(ZONE);

		// Ngày sinh = hôm nay - age năm. Ngày cấp CCCD luôn sau ngày sinh >= 14 năm và <= hôm nay.
		private final LocalDate dobDate = today.minusYears(age);
		private final LocalDate nidIssueDate = today.minusYears(Math.max(1, Math.min(5, age - 14)));

		private final String dateOfBirth = cfg("dateOfBirth", dobDate + "T00:00:00");
		private final String nidDateOfIssue = cfg("nidDateOfIssue", nidIssueDate + "T07:00:00");
		private final String nationalId = cfg("nationalId", randomNationalId());
		private final String fullName = cfg("fullName", "Nguyen Van " + (char) ('A' + ThreadLocalRandom.current().nextInt(26)));
		private final String mobileNumber = cfg("mobileNumber", randomMobile());
		private final String address = cfg("address", "Ok, Phường Ba Đình, Thành phố Hà Nội");

		private static String randomNationalId() {
			ThreadLocalRandom r = ThreadLocalRandom.current();
			// 3 số mã tỉnh + 1 số giới tính/thế kỷ + 2 số năm sinh + 6 số ngẫu nhiên = 12 số
			return String.format("%03d%d%02d%06d", 1 + r.nextInt(96), r.nextInt(4), r.nextInt(100), r.nextInt(1_000_000));
		}

		private static String randomMobile() {
			String[] prefixes = { "032", "033", "034", "035", "036", "037", "038", "039",
					"070", "076", "077", "078", "079", "081", "082", "083", "084", "085", "090", "093" };
			ThreadLocalRandom r = ThreadLocalRandom.current();
			return prefixes[r.nextInt(prefixes.length)] + String.format("%07d", r.nextInt(10_000_000));
		}

		// ======================= BIẾN DÙNG CHUNG GIỮA CÁC STEP =======================
		private String accessToken;       // Cognito JWT, set ở loginUser
		private static String ebtAccessToken; // token eBao, set ở login_shouldReturnAccessToken
		private String journeyId;         // set ở journeyStart
		private String processId;         // set ở journeyStart (= proposalNo, dạng IZIPL...)
		private String billId;            // MỤC TIÊU: set ở billGeneration
		private String paymentAmount;     // set ở billGeneration
		private String sumInsured;        // set ở getPlanDetail (nếu có) hoặc -DsumInsured
		private String premium;           // set ở getPlanDetail (nếu có) hoặc -Dpremium

		// ======================= HELPER =======================
		private RequestSpecification spec(String screen) {
			return given()
					.contentType(ContentType.JSON)
					.accept(ACCEPT)
					.header("X-Secret-Key", secretKey)
					.header("User-Agent", uaPrefix + screen)
					.log().ifValidationFails();
		}

		private RequestSpecification authSpec(String screen) {
			Assert.assertNotNull(accessToken, "Chưa có accessToken - loginUser chưa chạy/thất bại");
			return spec(screen).header("Authorization", "Bearer " + accessToken);
		}

		private Map<String, Object> field(String id, Object value) {
			Map<String, Object> f = new HashMap<>();
			f.put("id", id);
			f.put("value", value);
			return f;
		}

		private Response submitField(String screen, Map<String, Object> data) {
			Assert.assertNotNull(processId, "Chưa có processId - journeyStart chưa chạy/thất bại");

			List<Map<String, Object>> fields = new ArrayList<>();
			data.forEach((k, v) -> fields.add(field(k, v)));

			Map<String, Object> body = new HashMap<>();
			body.put("processId", processId);
			body.put("fields", fields);

			return authSpec(screen)
					.body(body)
				.when()
					.post(baseUrl + "/journey/submit-field")
				.then()
					.log().ifValidationFails()
					.statusCode(200)
					.extract().response();
		}

		// ======================= TEST FLOW =======================
		@BeforeClass
		public void setup() {
			RestAssured.baseURI = ebaoUrl;
			System.out.println("[DATA] dob=" + dateOfBirth + ", nidIssue=" + nidDateOfIssue
					+ ", nationalId=" + nationalId + ", name=" + fullName + ", mobile=" + mobileNumber);
		}

		@Test
		public void login_shouldReturnAccessToken() {
			Map<String, String> body = new HashMap<>();
			body.put("username", ebtUsername);
			body.put("password", ebtPassword);

			Response response =
				given()
					.contentType(ContentType.JSON)
					.accept("*/*")
					.header("Cache-Control", "no-cache")
					.body(body)
					.log().ifValidationFails()   // không log.all() để khỏi lộ password
				.when()
					.post("/cas/ebao/v2/json/tickets")
				.then()
					.log().ifValidationFails()
					.statusCode(200)
					.time(lessThan(3000L))
					.body("access_token", notNullValue())
					.body("access_token", not(emptyString()))
					.body("expire_in", greaterThan(0))
					.body("authResult", equalTo(true))
					.body("auth_result", equalTo(true))
					.body("err_code", equalTo(""))
					.body("retry_times", equalTo(0))
					.body("trace_id", notNullValue())
					.extract().response();

			ebtAccessToken = response.jsonPath().getString("access_token");
		}

		@Test
		public void authGenerateOTP() {
			Map<String, Object> body = new HashMap<>();
			body.put("mobileNumber", phone);
			body.put("voiceProvider", "sms");
			body.put("isOtpResend", false);
			body.put("language", "vi");
			body.put("deviceId", deviceId);
			body.put("isConsentChecked", true);

			spec("LogIn")
				.header("X-Firebase-AppCheck", appCheckToken)
				.body(body)
			.when()
				.post(baseUrl + "/auth/generate-otp")
			.then()
				.statusCode(200);
		}

		@Test(dependsOnMethods = "authGenerateOTP")
		public void loginUser() {
			Map<String, Object> body = new HashMap<>();
			body.put("mpin", mpin);
			body.put("mobileNumber", phone);
			body.put("deviceType", "ios");
			body.put("deviceName", "iPhone14,2");
			body.put("deviceId", deviceId);
			body.put("appVersion", appVersion);
			body.put("appsflyerData", "{}");
			body.put("appsflyerId", deviceId);
			body.put("deviceToken", deviceToken);
			body.put("withEBTToken", false);

			Response res = given()
					.contentType(ContentType.JSON)
					.body(body)
				.when()
					.post(baseUrl + "/auth/validate-mpin-phone")
				.then()
					.statusCode(200)
					.extract().response();

			accessToken = res.jsonPath().getString("data.accessToken");
			Assert.assertNotNull(accessToken, "Không lấy được token, response: " + res.asString());
		}

		@Test(dependsOnMethods = { "loginUser", "login_shouldReturnAccessToken" })
		public void loadProductByRule() {
			Assert.assertNotNull(ebtAccessToken, "Chưa có token eBao - login_shouldReturnAccessToken thất bại");

			Map<String, Object> body = new HashMap<>();
			body.put("productId", "");
			body.put("ProductSubCategory", "1");
			body.put("Gender", gender);
			body.put("DOB", cfg("ruleDob", dobDate.toString()));   // cùng ngày sinh với người được BH
			body.put("ProductCategory", "1");

			Response res = given()
					.contentType(ContentType.JSON)
					.accept(ACCEPT)
					.header("Authorization", "Bearer " + ebtAccessToken)
					.header("User-Agent", uaPrefix + "SearchExtendedScreen")
					.body(body)
					.log().ifValidationFails()
				.when()
					.post(baseUrl + "/api/v1/master/ebao/load-product-by-rule")
				.then()
					.log().ifValidationFails()
					.statusCode(200)
					.extract().response();

			Assert.assertFalse(res.asString().isBlank(), "Response rỗng");
		}

		@Test(dependsOnMethods = "loadProductByRule")
		public void getPlanDetail() {
			Response res = spec("SearchExtendedScreen")
				.when()
					.get(baseUrl + "/master/products/plan/" + productId + "/" + planId)
				.then()
					.log().ifValidationFails()
					.statusCode(200)
					.body("id", notNullValue())
					.body("data.insurerKey", equalTo(carrierId))
					.body("data.productId", equalTo(productId))
					.body("data.planId", equalTo(planId))
					.extract().response();

			planId = res.jsonPath().getString("data.planId");
			productId = res.jsonPath().getString("data.productId");
			insurerKey = res.jsonPath().getString("data.insurerKey");
			tenor = res.jsonPath().getString("data.tenor");

			// Ưu tiên giá trị truyền từ ngoài; nếu không có thì thử đọc từ response plan.
			// TODO: đối chiếu tên field thật trong response getPlanDetail của bạn.
			sumInsured = cfg("sumInsured", res.jsonPath().getString("data.sumInsured"));
			premium = cfg("premium", res.jsonPath().getString("data.premium"));
			System.out.println("[PLAN] tenor=" + tenor + ", sumInsured=" + sumInsured + ", premium=" + premium);
		}

		@Test(dependsOnMethods = "getPlanDetail")
		public void journeyStart() {
			Map<String, Object> body = new HashMap<>();
			body.put("carrierId", insurerKey);
			body.put("planId", planId);
			body.put("productId", productId);
			body.put("carrierProductSubCategory", "1");
			body.put("carrierProductCategory", "1");

			Response res = authSpec("SearchExtendedScreen")
					.body(body)
				.when()
					.post(baseUrl + "/journey/start")
				.then()
					.log().ifValidationFails()
					.statusCode(200)
					.body("id", notNullValue())
					.extract().response();

			journeyId = res.jsonPath().getString("id");
			processId = res.jsonPath().getString("data.processId");
			Assert.assertNotNull(processId, "Không lấy được processId, response: " + res.asString());
		}

		@Test(dependsOnMethods = "journeyStart")
		public void submitFieldReview() {
			Assert.assertNotNull(sumInsured, "Thiếu sumInsured: truyền -DsumInsured=... hoặc map đúng field trong getPlanDetail");
			Assert.assertNotNull(premium, "Thiếu premium: truyền -Dpremium=... hoặc map đúng field trong getPlanDetail");

			Map<String, Object> data = new LinkedHashMap<>();

			// --- Chủ hợp đồng ---
			data.put("policyHolderLanguage", RELATION_SELF_LANG);
			data.put("policyHolderRelation", RELATION_SELF);
			data.put("policyHolderNationalId", nationalId);
			data.put("policyHolderNidDateOfIssue", nidDateOfIssue);
			data.put("policyHolderFullName", fullName);
			data.put("policyHolderDateOfBirth", dateOfBirth);
			data.put("policyHolderGender", gender);
			data.put("policyHolderCurrentAddress", address);
			data.put("policyHolderMobileNumber", mobileNumber);

			// --- Người được bảo hiểm ---
			data.put("insuredFullName", fullName);
			data.put("insuredDateOfBirth", dateOfBirth);
			data.put("insuredGender", gender);
			data.put("insuredNationalId", nationalId);
			data.put("insuredNidDateOfIssue", nidDateOfIssue);
			data.put("insuredAddress", address);
			data.put("insuredMobileNumber", mobileNumber);
			data.put("insuredEmail", "");
			data.put("isRenderInsuredSection", true);

			// --- Thông tin bảo hiểm ---
			data.put("sumInsured", sumInsured);
			data.put("insurerKey", insurerKey);
			data.put("insuredPeriod", tenor);
			data.put("premium", premium);

			// --- Khai báo sức khỏe (N = Không) ---
			data.put("questionnaire1", "N");
			data.put("questionnaire2", "N");
			data.put("questionnaire3", "N");

			// --- Xác nhận ---
			data.put("isInformationConfirmed", "Y");
			data.put("isAgreeTNC", "Y");
			data.put("isAgreeWithProductConsent", "Y");
			data.put("isHospitalList", "Y");
			data.put("isPaymentLinkConfirmed", "N");

			submitField("SubmitFieldReview", data);
		}

		@Test(dependsOnMethods = "submitFieldReview")
		public void billGeneration() {
			Map<String, Object> body = new HashMap<>();
			body.put("proposalNo", processId);
			body.put("paymentType", cfg("paymentType", "cash"));
			body.put("deviceType", cfg("deviceType", "ios"));

			Response res = authSpec("BillGeneration")
					.body(body)
				.when()
					.post(baseUrl + "/payment/bill-generation")
				.then()
					.log().ifValidationFails()
					.statusCode(200)
					.body("id", notNullValue())
					.body("data.billId", notNullValue())
					.body("data.paymentSucceeded", equalTo(false))
					.extract().response();

			billId = res.jsonPath().getString("data.billId");
			paymentAmount = res.jsonPath().getString("data.paymentAmount");

			System.out.println("journeyId     = " + journeyId);
			System.out.println("processId     = " + processId);
			System.out.println("billId        = " + billId);
			System.out.println("paymentAmount = " + paymentAmount);
		}
}
