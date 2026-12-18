package IZIon24API;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.emptyString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.lessThan;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import org.testng.Assert;
import org.testng.annotations.Test;

import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import testApi.ApiHelper;
import testApi.baseTest;

public class CreateP_CTP extends baseTest {
	
	ApiHelper apiHelper = new ApiHelper();
	PaymentPolicy paymentPolicy = new PaymentPolicy();
	
	// ======================= BIẾN DÙNG CHUNG GIỮA CÁC STEP =======================
		private static String EBTaccessToken; // set ở login_shouldReturnAccessToken
		private String journeyId;             // set ở journeyStart
		private String processId;             // set ở journeyStart (= proposalNo, dạng IZIPL...)
		private String billId;                // MỤC TIÊU: set ở billGeneration
		private String paymentAmount;         // set ở billGeneration	
		// ======================= TEST FLOW =======================

		@Test
		public void login_shouldReturnAccessToken() {
			Map<String, String> body = new HashMap<>();
			body.put("username", ebaoUser);
			body.put("password", ebaoPass);

			Response response =
				given()
					.contentType(ContentType.JSON)
					.accept("*/*")
					.header("Cache-Control", "no-cache")
					.body(body)
					.log().all()
				.when()
					.post("/cas/ebao/v2/json/tickets")
				.then()
					.log().all()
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

			// Lưu token để dùng cho các API sau (tương đương pm.environment.set)
			EBTaccessToken = response.jsonPath().getString("access_token");
			System.out.println("Access token: " + EBTaccessToken);
		}

		public static String getAccessToken() {
			return EBTaccessToken;
		}

		@Test(enabled = false)
		public void authGenerateOTP() {
			Map<String, Object> body = new HashMap<>();
			body.put("mobileNumber", phone);
			body.put("voiceProvider", "sms");
			body.put("isOtpResend", false);
			body.put("language", "vi");
			body.put("deviceId", deviceId);
			body.put("isConsentChecked", true);

			apiHelper.spec("LogIn")
				.header("X-Firebase-AppCheck", appCheckToken)
				.body(body)
			.when()
				.post(baseUrl + "/auth/generate-otp")
			.then()
				.statusCode(200);
		}

		@Test
		public void loginUser() {
			Map<String, Object> body = new HashMap<>();
			body.put("mpin", mpin);
			body.put("mobileNumber", phone);
			body.put("deviceType", deviceType);
			body.put("deviceName", "iPhone14,2");
			body.put("deviceId", deviceId);
			body.put("appVersion", "0.0.784");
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

			System.out.println(res);
			ApiHelper.accessToken = res.jsonPath().getString("data.accessToken");
			
			
			Assert.assertNotNull(ApiHelper.accessToken, "Không lấy được token, response: " + res.asString());
		}
		

		// phụ thuộc cả login eBao (cần EBTaccessToken) để đảm bảo thứ tự chạy
		@Test(dependsOnMethods = { "loginUser", "login_shouldReturnAccessToken" })
		public void loadProductByRule() {
			Map<String, Object> body = new HashMap<>();
			body.put("ProductSubCategory", "29");
			body.put("engineCapacity", req("engineCapacity"));
			body.put("ProductCategory", "7");
			body.put("LangId", "vi_VN");

			Response res = given()
					.contentType(ContentType.JSON)
					.accept(ACCEPT)
					.header("Authorization", "Bearer " + EBTaccessToken) // token ngắn của eBao, khác JWT Cognito
					.header("User-Agent", uaPrefix + "SearchExtendedScreen")
					.body(body)
					.log().ifValidationFails()
				.when()
					.post("https://sandbox-sg-gw.insuremo.com/fecredit/1.0/v1/loadProductList")
				.then()
					.log().ifValidationFails()
					.statusCode(200)
					.extract().response();

			Assert.assertFalse(res.asString().isBlank(), "Response rỗng");
			System.out.println(res);
		}

		@Test(dependsOnMethods = "loadProductByRule")
		public void getPlanDetail() {
			Response res = apiHelper.spec("SearchExtendedScreen")
				.when()
					.get(baseUrl + "/master/products/plan/" + productId + "/" + planId)
				.then()
					.log().ifValidationFails()
					.statusCode(200)
					.body("id", notNullValue())
					.body("data.insurerKey", equalTo(carrierId))
					.body("data.categoryCode", equalTo("7"))
					.body("data.subCategoryCode", equalTo("29"))
					.body("data.productCode", equalTo(productCode))
					.body("data.productId", equalTo(productId))
					.body("data.planId", equalTo(planId))
//					.body("data.tenor", notNullValue())
					.extract().response();

			// Cập nhật biến dùng chung từ response thực tế
			planId = res.jsonPath().getString("data.planId");
			productId = res.jsonPath().getString("data.productId");
			insurerKey = res.jsonPath().getString("data.insurerKey");

		}

		@Test(dependsOnMethods = {"loginUser","getPlanDetail"})
		public void journeyStart() {
			Map<String, Object> body = new HashMap<>();
			body.put("carrierId", insurerKey);
			body.put("planId", planId);
			body.put("productId", productId);
			body.put("carrierProductSubCategory", "29");
			body.put("carrierProductCategory", "7");
			body.put("engineCapacity", req("engineCapacity"));
			
			Response res = apiHelper.authSpec("SearchExtendedScreen")
					.body(body)
				.when()
					.post(baseUrl + "/journey/start")
				.then()
					.log().ifValidationFails()
					.statusCode(200)
					.body("id", notNullValue())
					.extract().response();

			JsonPath json = res.jsonPath();
			journeyId = json.getString("id");
			processId = json.getString("data.processId");
			ApiHelper.reviewFields = json.getList("data.fields");

			System.out.println("done journeyStart");
			Assert.assertNotNull(processId, "Không lấy được processId, response: " + res.asString());
			System.out.println("processID: " + processId);
		}

		@Test(dependsOnMethods = "journeyStart")
		public void submitIdentity() {
		    String chassisNumber = req("chassisNumber");
		    boolean hasChassis = chassisNumber != null && !chassisNumber.isBlank();

		    for (Map<String, Object> f : ApiHelper.reviewFields) {
		        String id = String.valueOf(f.get("id"));

		        switch (id) {
		            case "duration"         -> f.put("value", req("duration"));
		            case "riders"           -> f.put("value", req("riders")); // mua thêm BH người ngồi trên xe
		            case "inputManual"      -> f.put("value", "plateNumberButton");
		            case "mrcOwnerFullName" -> f.put("value", fullName);
		            case "mrcPlateNumber"   -> f.put("value", req("plateNumber"));
		            case "mrcChassisNumber" -> f.put("value", chassisNumber);
		            case "mrcEngineNumber"  -> {
		                if (!hasChassis) f.put("value", req("engineNumber"));
		            }
		            default -> { }
		        }
		    }

		    Map<String, Object> body = new LinkedHashMap<>();
		    body.put("processId", processId);
		    body.put("fields", ApiHelper.reviewFields);

		    Response res = apiHelper.authSpec("IdentityVerification")
		            .contentType("application/json; charset=UTF-8")
		            .body(body)
		        .when()
		            .post(baseUrl + "/journey/submit-field")
		        .then()
		            .log().ifValidationFails()
		            .statusCode(200)
		            .body("data.currentStage", equalTo("CTP_Review"))
		            .extract().response();

		    ApiHelper.reviewFields = res.jsonPath().getList("data.fields");
		    Assert.assertNotNull(ApiHelper.reviewFields, res.asString());
		}

		@Test(dependsOnMethods = "submitIdentity")
		public void submitReview() {
		    apiHelper.fillFromExcel("isInformationConfirmed");
		    apiHelper.fillFromExcel("isAgreeTNC");
		    apiHelper.fillFromExcel("isAgreeWithProductConsent");

		    Map<String, Object> body = new LinkedHashMap<>();
		    body.put("processId", processId);
		    body.put("fields", ApiHelper.reviewFields);

		    Response res = apiHelper.authSpec("SHE_Review")
		            .contentType("application/json; charset=UTF-8")
		            .body(body)
		        .when()
		            .post(baseUrl + "/journey/submit-field")
		        .then()
		            .log().ifValidationFails()
		            .statusCode(200)
		            .extract().response();

		    System.out.println("Stage: " + res.jsonPath().getString("data.currentStage"));
		    ApiHelper.reviewFields = res.jsonPath().getList("data.fields");
		    Assert.assertNotNull(ApiHelper.reviewFields, "Không có data.fields, response: " + res.asString());
		}
						
		@Test(dependsOnMethods = "submitReview")
		public void submitPayment() {
			apiHelper.fillFromExcel("paymentMethod");
			
			Map<String, Object> body = new LinkedHashMap<>();
			body.put("processId", processId);
			body.put("fields", ApiHelper.reviewFields);
			
			apiHelper.authSpec("PAYMENT_WAITING")
					.contentType("application/json; charset=UTF-8")
					.body(body)
				.when()
					.post(baseUrl + "/journey/submit-field")
				.then()
					.log().ifValidationFails()
					.statusCode(200)
					.extract().response();
			
			System.out.println(body);
		}
		
		@Test(dependsOnMethods = "submitPayment")
		public void billGeneration() {
			Map<String, Object> body = new HashMap<>();
			body.put("proposalNo", processId);                 // proposalNo trùng processId (IZIPL...)
			body.put("paymentType", paymentType);
			body.put("deviceType", deviceType);

			Response res = apiHelper.authSpec("BillGeneration")
					.body(body)
				.when()
					.post(baseUrl + "/payment/bill-generation")
				.then()
					.log().ifValidationFails()
					.statusCode(200)
					.body("id", notNullValue())
					.body("data.billId", notNullValue())
					.body("data.paymentSucceeded", equalTo(false)) // vừa tạo bill nên chưa thanh toán
					.extract().response();

			billId = res.jsonPath().getString("data.billId");
			paymentAmount = res.jsonPath().getString("data.paymentAmount");
			System.out.println("journeyId     = " + journeyId);
			System.out.println("processId     = " + processId);
			System.out.println("billId        = " + billId);
			System.out.println("paymentAmount = " + paymentAmount);
		}
		
		@Test(dependsOnMethods = "billGeneration", enabled = false)
		public void paymentBill() {			
			paymentPolicy.LoginGetToken();			
			JsonPath bill = paymentPolicy.getBill(billId);
			Response confirm = paymentPolicy.payment(billId, bill);
			
			System.out.println("Thanh toán billId = " + billId);
			System.out.println("Status: " + confirm.statusCode());
			System.out.println("Body: " + confirm.asString());
		}
	
}
