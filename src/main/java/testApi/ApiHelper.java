package testApi;

import static io.restassured.RestAssured.given;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.testng.Assert;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;



public class ApiHelper extends baseTest  {
	
	// ======================= BIẾN MÀ HELPER CẦN DÙNG =======================
		public static String accessToken;                      // set ở loginUser
		public static List<Map<String, Object>> reviewFields;  // set ở journeyStart / submit-field

		// ======================= REQUEST =======================
		/** Request cơ bản: có secret key + user-agent theo màn hình. */
		public RequestSpecification spec(String screen) {
			return given()
					.contentType(ContentType.JSON)
					.accept(ACCEPT)
					.header("X-Secret-Key", secretKey)
					.header("User-Agent", uaPrefix + screen)
					.log().ifValidationFails();
		}

		/** Request cơ bản + Bearer token (lấy từ loginUser). */
		public RequestSpecification authSpec(String screen) {
			Assert.assertNotNull(accessToken, "Chưa có accessToken - loginUser chưa chạy/thất bại");
			return spec(screen).header("Authorization", "Bearer " + accessToken);
		}

		// ======================= FORMAT DỮ LIỆU =======================
		public static String money(String v) {
			return v == null ? null : new BigDecimal(v.replace(",", ""))
					.stripTrailingZeros()
					.toPlainString();
		}

		/** yyyy-MM-dd -> yyyy-MM-ddT07:00:00+07:00 (đúng format API trả về). */
		public static String apiDate(String isoDate) {
			return isoDate + "T07:00:00+07:00";
		}

		/** API chỉ nhận M / F. */
		public static String genderCode(String v) {
			String g = v.trim().toLowerCase();
			if (g.equals("m") || g.equals("male") || g.equals("nam")) return "M";
			if (g.equals("f") || g.equals("female") || g.equals("nữ") || g.equals("nu")) return "F";
			throw new IllegalArgumentException("Giới tính không hợp lệ: " + v);
		}

		// ======================= XỬ LÝ reviewFields =======================
		private Map<String, Object> findField(String fieldId) {
			Assert.assertNotNull(reviewFields, "Chưa có reviewFields - step trước chưa chạy/thất bại");
			return reviewFields.stream()
					.filter(f -> fieldId.equals(f.get("id")))
					.findFirst()
					.orElseThrow(() -> new AssertionError("Không tìm thấy field: " + fieldId));
		}

		/** Field đã có giá trị -> giữ nguyên; trống -> lấy từ Excel. */
		public void fillIfEmpty(String fieldId, Supplier<String> excelValue) {
			Map<String, Object> field = findField(fieldId);

			Object current = field.get("value");
			if (current == null || current.toString().isBlank()) {
				field.put("value", excelValue.get()); // chỉ đọc Excel khi cần
			}
			System.out.println(fieldId + " = " + field.get("value"));
		}

		/** Luôn lấy giá trị từ Excel, ghi đè value API trả về. */
		public void fillFromExcel(String fieldId) {
			Map<String, Object> field = findField(fieldId);

			String value = req(fieldId).trim();
			Object oldValue = field.put("value", value);
			System.out.println(fieldId + ": " + oldValue + " -> " + value);
		}
		
		/** Các câu questionnaire không được là Y, nếu có thì fail test. */
		public void validateQuestionnaire(String... fieldIds) {
			List<String> invalid = new ArrayList<>();

			for (String fieldId : fieldIds) {
				if ("Y".equalsIgnoreCase(req(fieldId).trim())) {
					invalid.add(fieldId);
				}
			}

			if (!invalid.isEmpty()) {
				Assert.fail("questionnaire must required N (đang là Y: " + String.join(", ", invalid) + ")");
			}
		}
}
