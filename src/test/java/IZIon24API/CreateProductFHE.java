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

public class CreateProductFHE extends baseTest {
	
	ApiHelper apiHelper = new ApiHelper();
	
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

		@Test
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
			body.put("productId", "");
			body.put("ProductSubCategory", "1");
			body.put("Gender", gender);
			body.put("DOB", dateOfBirth);
			body.put("ProductCategory", "1");

			Response res = given()
					.contentType(ContentType.JSON)
					.accept(ACCEPT)
					.header("Authorization", "Bearer " + EBTaccessToken) // token ngắn của eBao, khác JWT Cognito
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
			Response res = apiHelper.spec("SearchExtendedScreen")
				.when()
					.get(baseUrl + "/master/products/plan/" + productId + "/" + planId)
				.then()
					.log().ifValidationFails()
					.statusCode(200)
					.body("id", notNullValue())
					.body("data.insurerKey", equalTo(carrierId))
					.body("data.categoryCode", equalTo("2"))
					.body("data.subCategoryCode", equalTo("12"))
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
			body.put("carrierProductSubCategory", "12");
			body.put("carrierProductCategory", "2");
			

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
		public void submitRegistration() {
			ApiHelper.reviewFields.forEach(f -> System.out.println("Màn 1: " + f.get("id")));
			apiHelper.fillFromExcel("numberOfInsuredMember");
			
		    Map<String, Object> body = new LinkedHashMap<>();
		    body.put("processId", processId);
		    body.put("fields", ApiHelper.reviewFields);

		    Response res = apiHelper.authSpec("ReviewInformation")
		            .contentType("application/json; charset=UTF-8")
		            .body(body)
		        .when()
		            .post(baseUrl + "/journey/submit-field")
		        .then()
		            .log().ifValidationFails()
		            .statusCode(200)
		            .extract().response();

		    ApiHelper.reviewFields = res.jsonPath().getList("data.fields");
		    Assert.assertNotNull(ApiHelper.reviewFields, "Không có data.fields, response: " + res.asString());

		    ApiHelper.reviewFields.forEach(f -> System.out.println("Màn 2: " + f.get("id")));
		}
		
		@Test(dependsOnMethods = "submitRegistration")
		public void submitIdentity() {
			apiHelper.fillIfEmpty("policyHolderNationalId",     () -> nationalId);
			apiHelper.fillIfEmpty("policyHolderNidDateOfIssue", () -> ApiHelper.apiDate(nidDateOfIssue));
			apiHelper.fillIfEmpty("policyHolderFullName",       () -> fullName);
			apiHelper.fillIfEmpty("policyHolderDateOfBirth",    () -> ApiHelper.apiDate(dateOfBirth));
			apiHelper.fillIfEmpty("policyHolderGender",         () -> ApiHelper.genderCode(gender));
			apiHelper.fillIfEmpty("policyHolderProvince",       () -> req("provinceCode")); // vd: 01
			apiHelper.fillIfEmpty("policyHolderWard",           () -> req("wardCode"));     // vd: 00004
			apiHelper.fillIfEmpty("policyHolderAddress",        () -> address);
			apiHelper.fillIfEmpty("policyHolderMobileNumber",   () -> phone);
			
			// Người 1
			apiHelper.fillIfEmpty("policyHolderRelation_1", () -> req("insured1Relation"));   // 1=Bản thân, 2=Vợ/Chồng, 3=Con, 10=Cha/Mẹ
			apiHelper.fillIfEmpty("insuredFullName_1",      () -> req("insured1FullName"));
			apiHelper.fillIfEmpty("insuredMemberDob_1",     () -> ApiHelper.apiDate(req("insured1Dob")));
			apiHelper.fillIfEmpty("insuredGender_1",        () -> ApiHelper.genderCode(req("insured1Gender")));
			apiHelper.fillIfEmpty("insuredNationalId_1",    () -> req("insured1NationalId"));

			// Người 2
			apiHelper.fillIfEmpty("policyHolderRelation_2", () -> req("insured2Relation"));
			apiHelper.fillIfEmpty("insuredFullName_2",      () -> req("insured2FullName"));
			apiHelper.fillIfEmpty("insuredMemberDob_2",     () -> ApiHelper.apiDate(req("insured2Dob")));
			apiHelper.fillIfEmpty("insuredGender_2",        () -> ApiHelper.genderCode(req("insured2Gender")));
			apiHelper.fillIfEmpty("insuredNationalId_2",    () -> req("insured2NationalId"));

			// Người 3
			apiHelper.fillIfEmpty("policyHolderRelation_3", () -> req("insured3Relation"));
			apiHelper.fillIfEmpty("insuredFullName_3",      () -> req("insured3FullName"));
			apiHelper.fillIfEmpty("insuredMemberDob_3",     () -> ApiHelper.apiDate(req("insured3Dob")));
			apiHelper.fillIfEmpty("insuredGender_3",        () -> ApiHelper.genderCode(req("insured3Gender")));
			apiHelper.fillIfEmpty("insuredNationalId_3",    () -> req("insured3NationalId"));

			
			Map<String, Object> body = new LinkedHashMap<>();
			body.put("processId", processId);
			body.put("fields", ApiHelper.reviewFields);

			

			Response res = apiHelper.authSpec("ReviewInformation")
					.contentType("application/json; charset=UTF-8")
					.body(body)
				.when()
					.post(baseUrl + "/journey/submit-field")
				.then()
					.log().ifValidationFails()
					.statusCode(200)
					.extract().response();
			
			// Cập nhật reviewFields sang màn hình SHE_Questionnaire
			
			ApiHelper.reviewFields = res.jsonPath().getList("data.fields");
			System.out.println(res);
		}
			
		@Test(dependsOnMethods = "submitIdentity")
		public void submitQuestionnaire() {
			apiHelper.fillFromExcel("questionnaire1");
			apiHelper.fillFromExcel("questionnaire2");
			apiHelper.fillFromExcel("questionnaire3");
			
			
			Map<String, Object> body = new LinkedHashMap<>();
			body.put("processId", processId);
			body.put("fields", ApiHelper.reviewFields);
			
			Response res = apiHelper.authSpec("SHE_Questionnaire")
					.contentType("application/json; charset=UTF-8")
					.body(body)
				.when()
					.post(baseUrl + "/journey/submit-field")
				.then()
					.log().ifValidationFails()
					.statusCode(200)
					.extract().response();
			
			// Cập nhật reviewFields sang màn hình SHE_Questionnaire
			ApiHelper.reviewFields = res.jsonPath().getList("data.fields");
			ApiHelper.reviewFields.forEach(f -> System.out.println(
							f.get("id") + " | value=" + f.get("value")
							+ " | required=" + f.get("required")
							+ " | options=" + f.get("options")));
		}
			
		@Test(dependsOnMethods = "submitQuestionnaire")
		public void submitReview() {
			apiHelper.fillFromExcel("isInformationConfirmed");
			apiHelper.fillFromExcel("isAgreeTNC");
			
			
		    // Field riêng theo từng luồng
		    if (isGoodlife) {
		    	apiHelper.fillFromExcel("agentCode");
		    	apiHelper.fillFromExcel("agentSupervisorCode");
		    } else if(isSingleHealth || isInpatient || isHospitalCash || isFamaliHealth) {
		    	apiHelper.fillFromExcel("isAgreeWithProductConsent");
		    	apiHelper.fillFromExcel("isHospitalList");
		    } else if(isMedicashCare) {
		    	apiHelper.fillFromExcel("isAgreeWithProductConsent");
			}
			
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
//					.log().all() //nếu lỗi mở lên để xem log lỗi
					.statusCode(200)
					.extract().response();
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
	
}
