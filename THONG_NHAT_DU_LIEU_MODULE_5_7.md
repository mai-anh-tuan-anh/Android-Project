# Đề xuất hợp đồng dữ liệu chung cho module 5–7

**Phiên bản 1 · 20/11/2026**  
Phạm vi: Kho món cá nhân, Nấu hôm nay, Mua sắm; phối hợp với module Công thức/Khẩu phần.

> Đây là baseline dữ liệu module 5–7. Quyết định được người dùng chốt trong `BAN_GIAO_DU_AN_ANDROID.md` có hiệu lực cao hơn ghi chú đề xuất cũ tại đây. Các quy tắc cần chủ module khác xác nhận vẫn được đánh dấu chờ nhóm. Phương án không thay đổi bộ màn hình hoặc luồng đã thiết kế.

## 1. Mã định danh

- `recipeId` là ID tài liệu Firebase dạng chuỗi, duy nhất và bất biến. Tạo ID khi tạo công thức; không tạo từ tên món. Đổi tên, sửa công thức hoặc đồng bộ offline không đổi ID.
- Ánh xạ tương thích đã chốt riêng trong Module 6/7: `sample-canh-chua-ca` và `recipe-0001` là cùng món về nghiệp vụ. Giữ nguyên ID và khẩu phần của bản ghi cá nhân/kế hoạch cũ; không tự gộp hoặc xóa nếu cả hai ID đã có trong kế hoạch. Khi tính công thức dùng catalog ID `recipe-0001`; món mới lấy từ catalog lưu canonical ID. Không suy luận alias theo tên. Không migration dữ liệu vì ánh xạ này.
- `ingredientId` là ID chuỗi trong danh mục nguyên liệu chuẩn dùng chung. Tên hiển thị có thể sửa; không dùng tên hiển thị làm khóa. Từ đồng nghĩa chỉ cùng nguyên liệu khi được nhóm ánh xạ rõ vào cùng ID.
- Mỗi dòng nguyên liệu công thức có `recipeIngredientId` ổn định trong công thức. Danh sách mua sắm lưu nguồn theo `recipeId` và `recipeIngredientId`, không dựa vào vị trí dòng hoặc tên nguyên liệu.
- Dữ liệu cá nhân lưu ID món trên thiết bị. Đồng bộ kho công thức không xóa yêu thích, bộ sưu tập, ghi chú, kế hoạch hay danh sách mua sắm.

## 2. Khẩu phần và số lượng

- `baseServings` của công thức và `servings` người dùng chọn là số nguyên dương trong `1..999`, đã được người dùng chốt cho module 3/6/7. SQLite/UI phải cùng kiểm tra giới hạn. Migration module 6 giữ dữ liệu cũ và nới constraint từ `1..99` lên `1..999`.
- Lượng nguyên liệu định lượng được tính bằng `lượng gốc × servings / baseServings`. Tính bằng số thập phân chính xác (Java `BigDecimal`), giữ giá trị gốc, và chỉ làm tròn khi hiển thị tới 2 chữ số thập phân. Với lượng nhỏ, dùng đơn vị phù hợp trong danh mục đơn vị nấu ăn ở mục K.4 của bàn giao. Khẩu phần mới không tự thay đổi thời gian nấu.
- Lượng định tính như “vừa đủ”, “một ít” không nhân theo khẩu phần. Giữ nguyên mô tả định tính và không cộng nó với lượng số.
- Mỗi món chỉ có một dòng trong kế hoạch hiện tại. Thêm lại món đã có sẽ mở/chọn dòng đó, không tạo bản trùng; người dùng chỉnh khẩu phần trên dòng hiện có.

## 3. Danh mục và quy đổi đơn vị

- Mỗi nguyên liệu công thức nên tham chiếu `ingredientId`, lượng số tùy chọn, `unitId` chuẩn và ghi chú định tính tùy chọn. Mục nhập tay được phép không có `ingredientId`.
- Chỉ quy đổi trong cùng đại lượng: khối lượng (`mg`, `g`, `kg`) và thể tích (`ml`, `l`). Không quy đổi khối lượng ↔ thể tích nếu chưa có dữ liệu khối lượng riêng. Đơn vị đếm (`quả`, `cái`, `nhánh`...) chỉ gộp khi cùng `unitId` hoặc có ánh xạ tương đương được nhóm duyệt; không tự suy đoán.
- Khi gộp, tính trên đơn vị chuẩn của đại lượng (g hoặc ml) rồi hiển thị bằng đơn vị chuẩn nhất quán. Nguyên liệu không có ID chuẩn, khác đại lượng, hoặc lượng định tính không bị gộp nhầm. Khóa gộp cũng phân biệt loại lượng (định lượng/định tính). Danh sách có thể có nhiều dòng cùng tên khi chúng có đơn vị/đại lượng không tương thích.

## 4. Kế hoạch và danh sách mua sắm

- Kế hoạch lưu cục bộ gồm `recipeId` duy nhất, khẩu phần đã chọn và thứ tự hiển thị. Danh sách mua sắm được tạo từ các món và khẩu phần trong kế hoạch; không tạo lại bằng cách cộng dồn vào kết quả cũ.
- Khi người dùng chủ động bấm **Tạo danh sách mua sắm** từ Nấu hôm nay, phải tính lại nguyên liệu theo `servings/baseServings`, đối chiếu lượng pantry còn dùng được rồi thay thế các mục công thức trong giao dịch; không xóa danh sách cũ trước khi tính và lưu thành công. Nếu pantry đủ, dòng thuộc `Đã có`; nếu chỉ đủ một phần, dòng `Cần mua` lưu lượng còn thiếu (cần 2 quả, Tủ có 1 quả thì mua 1 quả). Không trừ lượng chưa biết, quá hạn hoặc có đơn vị không tương thích. Dòng định tính vẫn giữ nội dung, trừ nước dùng trong nấu ăn (ví dụ `Nước · Vừa đủ`) vì không phải món cần mua; nước đóng chai có thể được thêm thủ công. Mục thủ công mới mặc định `Cần mua`; giữ đúng nguồn `RecipeIngredient`, không thay bằng dữ liệu tự dựng.
- Module 6 cho phép lọc nguồn chọn món theo danh sách hiện có, món yêu thích hoặc một bộ sưu tập cụ thể. Tìm kiếm lọc trong nguồn đang chọn; đổi nguồn không làm mất các `recipeId` đã tích hay khẩu phần của món đã có trong kế hoạch.
- Mỗi danh sách mua sắm có các mục tổng hợp và các đóng góp nguồn theo món/dòng nguyên liệu. Khóa gộp đề xuất: `ingredientId + đại lượng + unitId chuẩn + loại lượng`; nhờ vậy có thể tính lại khi đổi khẩu phần hoặc bỏ món mà không làm mất nguồn còn lại.
- Khi kế hoạch thay đổi sau khi danh sách mua sắm đã được tạo, tự tính lại các mục công thức theo kế hoạch hiện tại và giữ nguyên mục thêm tay; không hiển thị hộp thoại xác nhận. Ghi công thức và snapshot mới trong cùng một giao dịch. Nếu công thức thiếu dữ liệu, giữ nguyên danh sách gần nhất.
- Danh sách chỉ có hai trạng thái: `Cần mua` và `Đã có` (nguyên liệu hiện có sẵn ở nhà). Nút tích chuyển trực tiếp qua lại giữa hai trạng thái mà không đổi tab; mục rời ngay khỏi danh sách đang xem và được hiển thị trong tab trạng thái còn lại. Sau thao tác, giữ nguyên tab đang chọn. Chạm chip luôn lọc đúng trạng thái đó; không có trạng thái riêng `Đã mua`. Khi tạo/cập nhật từ công thức, trạng thái tính theo lượng thiếu sau khi đối chiếu pantry; mục `Cần mua` chỉ mang phần chưa được bù từ Tủ. Nếu người dùng đã tích `Đã có`, chỉ giữ lựa chọn khi kết quả tính lại vẫn xác nhận đủ tồn; nếu có thiếu hụt thì chuyển về `Cần mua`. Mục không còn nguồn công thức sẽ bị loại nếu chỉ do công thức tạo; mục thêm tay vẫn giữ.
- Nút cuối danh sách mua sắm là `Xóa toàn bộ`; yêu cầu xác nhận trước khi xóa tất cả mục của danh sách. Nút thêm nguyên liệu vẫn mở form tạo mục; sửa từng mục qua thao tác chạm vào thẻ.
- Mục người dùng thêm có đóng góp riêng. Nếu cùng nguyên liệu/đơn vị với mục công thức thì hiển thị chung một dòng nhưng giữ riêng đóng góp thủ công để cập nhật công thức không xóa nó; nếu không cùng khóa gộp thì hiển thị dòng riêng.
- Khi người dùng sửa lượng của mục tổng hợp, lưu phần điều chỉnh của người dùng riêng với tổng tính từ công thức. Lần cập nhật sau áp dụng lại phần điều chỉnh trên tổng mới; không cho lưu tổng lượng âm. Nếu toàn bộ nguồn công thức bị bỏ, giữ đóng góp thủ công và phần điều chỉnh như mục do người dùng quản lý.
- Đồng bộ kế hoạch diễn ra tự động khi mở danh sách Mua sắm. Nếu người dùng muốn tạo lại danh sách ngay, nút **Tạo danh sách mua sắm** trên Nấu hôm nay vẫn thay toàn bộ mục công thức theo kế hoạch hiện tại.

**Tình trạng code Module 7 (07/12/2026):** danh sách mua sắm và Tủ nguyên liệu lưu cục bộ trong SQLite; có thêm/sửa/xóa, xóa toàn bộ sau xác nhận, đổi trạng thái tức thời, Hoàn tác, lọc hai trạng thái, chuẩn hóa đơn vị và đối chiếu tồn kho. Nút tạo danh sách đọc catalog cục bộ, tính khẩu phần bằng `BigDecimal`, gộp nguyên liệu theo ID và đơn vị tương thích, giữ mô tả định tính, trừ lượng pantry còn dùng được khỏi nhu cầu và thay danh sách cũ trong giao dịch. Mục `Cần mua` ghi phần lượng còn thiếu; mục chỉ chuyển sang `Đã có` khi pantry bù đủ. Mỗi dòng kế hoạch được tính theo khẩu phần; hai ID alias vẫn giữ bản ghi kế hoạch riêng và nếu cùng tồn tại thì thao tác dừng an toàn, không sinh danh sách có thể đếm trùng. Khi kế hoạch thay đổi, danh sách công thức tự đồng bộ và giữ các mục thủ công, không bật hộp thoại xác nhận. Nếu công thức thiếu định lượng hoặc tham chiếu nguyên liệu không hợp lệ, thao tác giữ danh sách cũ. Danh mục lối đi được suy ra từ tên chuẩn/alias; tên không nhận diện được vào `Khác`. Không yêu cầu hoặc thêm `groupName` vào Firebase. Catalog export hiện có một công thức đầy đủ; các món khác cần dữ liệu thật để có thể tính chính xác.

## 5. Hành vi dữ liệu cá nhân và món bị gỡ

- Khóa `Favorite` là `recipeId`; lưu lặp lại là idempotent. Bộ sưu tập và ghi chú cũng liên kết bằng `recipeId`, không nhân bản dữ liệu công thức.
- Lịch sử xem là dữ liệu cục bộ, giữ tối đa 10 `recipeId` khác nhau; mỗi `recipeId` chỉ có một dòng. Xem lại cập nhật thời điểm và đưa món lên đầu, sắp xếp mới nhất trước, đồng thời xóa dòng quá 3 ngày. Xóa bộ sưu tập cần xác nhận; xóa bộ sưu tập và các liên kết của nó nhưng giữ `Favorite` và `RecipeNote` độc lập.
- Form tạo/sửa bộ sưu tập lấy món từ toàn bộ catalog cục bộ khi catalog có dữ liệu; nếu catalog rỗng thì dùng 5 fixture preview. Danh sách tải từng nhóm 20 món khi người dùng cuộn gần cuối; ô tìm kiếm lọc danh sách sau debounce 1 giây. Lựa chọn được giữ theo `recipeId` qua tìm kiếm và tải thêm. Món đã lưu trong dữ liệu cá nhân nhưng không còn trong catalog vẫn được giữ khi sửa bộ sưu tập.
- Khi món bị gỡ khỏi kho công khai, ẩn khỏi danh mục công khai nhưng không xóa dữ liệu cá nhân đang tham chiếu. Giữ tên/ảnh snapshot tối thiểu để màn hình cá nhân hiển thị mục đã gỡ; ghi chú vẫn đọc được. Không tự xóa dòng mua sắm hoặc kế hoạch của người dùng khi đồng bộ.

## 6. Mô hình bảng SQLite tối thiểu đề xuất

| Bảng | Khóa và trường cốt lõi |
| --- | --- |
| `Recipe` | `recipeId TEXT PRIMARY KEY`, `baseServings INTEGER`, trạng thái công khai và các trường nội dung do module công thức quản lý |
| `Ingredient` | `ingredientId TEXT PRIMARY KEY`, tên hiển thị, nhóm hiển thị, trạng thái hoạt động |
| `RecipeIngredient` | `recipeIngredientId TEXT PRIMARY KEY`, `recipeId`, `ingredientId NULL`, `amountDecimal TEXT NULL`, `unitId NULL`, ghi chú định tính, thứ tự |
| `Favorite` | `recipeId TEXT PRIMARY KEY`, thời điểm lưu, snapshot hiển thị tối thiểu |
| `Collection`, `CollectionRecipe` | ID bộ sưu tập; bảng liên kết có khóa duy nhất `(collectionId, recipeId)` |
| `RecipeNote` | Khóa duy nhất `recipeId`, nội dung ghi chú và thời điểm cập nhật |
| `RecipeViewHistory` | Khóa duy nhất `recipeId`, thời điểm xem gần nhất; cập nhật thay vì thêm trùng |
| `MealPlan`, `MealPlanRecipe` | ID kế hoạch; khóa duy nhất `(planId, recipeId)`, `servings`, thứ tự |
| `ShoppingList` | `listId`, `planId`, snapshot kế hoạch, trạng thái hiện hành và thời điểm cập nhật |
| `ShoppingListItem` | `itemId`, `listId`, nguyên liệu chuẩn hoặc tên thủ công, danh mục, đơn vị/đại lượng/loại lượng, lượng tổng, phần điều chỉnh, trạng thái |
| `ShoppingContribution` | `itemId`, `recipeId`, `recipeIngredientId`, lượng nguồn đã tính; khóa duy nhất theo mục và dòng nguồn |
| `ShoppingManualContribution` | `manualContributionId`, `itemId`, tên hoặc `ingredientId`, lượng/đơn vị, thời điểm thêm; giữ độc lập với đóng góp công thức |

Lượng thập phân lưu dạng chuỗi chuẩn để tránh sai số nhị phân; parse/tính bằng `BigDecimal`. Tên bảng/cột có thể điều chỉnh theo codebase, nhưng hợp đồng khóa và hành vi cần giữ.

## 7. Điểm cần nhóm xác nhận trước khi đóng hợp đồng

1. `recipeId` Firebase bất biến và danh mục `ingredientId` dùng chung đã được người dùng chấp nhận; cần chủ module 9 xác nhận cấu trúc triển khai.
2. Giới hạn khẩu phần `1..999` đã được người dùng chốt; chủ module 3/7 áp dụng cùng contract.
3. Quy tắc trạng thái khi cập nhật số lượng tăng (đặt lại `Cần mua`) là đề xuất được người dùng giao Người 3 lựa chọn; chủ module 7 xác nhận chi tiết khi triển khai.
4. Danh mục đơn vị và quy đổi cơ sở do người dùng cung cấp đã ghi tại bàn giao mục K.4. Người điều phối schema/module 7 chuyển danh mục đó thành dữ liệu chuẩn; chỉ thêm alias/quy đổi mới sau khi xác minh.

