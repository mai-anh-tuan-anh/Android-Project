# Duyệt nội dung catalog revision 2

**Candidate để duyệt nội bộ. Chín món mới là nội dung tự biên soạn, chưa được nhóm phê duyệt hoặc công bố.** Các trường PUBLISHED phục vụ kiểm thử candidate như một snapshot khả dụng. Ngày công bố và cập nhật của món mới sẽ được ghi khi phát hành. Nhãn chế độ ăn đang để trống.

Tên món và ảnh lấy từ PreviewRecipeCatalog và drawable trong repo. Ảnh đều là ảnh bìa; chưa có ảnh từng bước. Ảnh gà thuộc bộ minh họa ImageGen được mô tả trong THIET_KE.md. Với tám ảnh còn lại, repo xác nhận file nguồn nhưng chưa dùng thông tin đó làm xác nhận quyền công bố.

Ngưỡng nhiệt độ chín của gà, cá, thịt heo băm và cơm hâm lại tham chiếu [bảng nhiệt độ an toàn của FoodSafety.gov](https://www.foodsafety.gov/food-safety-charts/safe-minimum-internal-temperatures). Cách làm nguội và bảo quản cơm tham chiếu [Food Standards Agency](https://www.food.gov.uk/print/pdf/node/4286#page=2). Định lượng, hướng dẫn và timer là bản biên soạn của đợt này. Timer hỗ trợ theo dõi thời gian. Kiểm tra độ chín trước khi chuyển bước. Các món chưa được nấu thử để nghiệm thu.

Kiểm tra trước khi duyệt: nấu thử khẩu phần gốc, xác nhận dấu hiệu chín và mốc timer; xác nhận tên nguyên liệu, alias và quyền dùng ảnh công khai. Kiểm tra riêng cá basa và cá dùng trong Canh chua cá vì hai ID đại diện cho hai mức định danh khác nhau.

## Nguyên liệu mới

Nhóm trong bảng phục vụ biên tập. Kho công khai giữ contract hiện hành và không thêm trường groupName vào các mục mới.

| ID | Tên chuẩn | Nhóm biên tập | Alias |
|---|---|---|---|
| ing-0006 | Cánh gà | Thịt | — |
| ing-0007 | Thịt ba chỉ heo | Thịt | thịt ba rọi, thịt ba chỉ, ba chỉ lợn |
| ing-0008 | Trứng gà | Trứng | hột gà |
| ing-0009 | Nước mắm | Gia vị | — |
| ing-0010 | Tỏi | Gia vị | — |
| ing-0011 | Đường trắng | Gia vị | đường cát trắng |
| ing-0012 | Dầu ăn | Gia vị | — |
| ing-0013 | Hành lá | Rau củ | — |
| ing-0014 | Rau muống | Rau củ | — |
| ing-0015 | Cá basa | Thủy sản | cá ba sa |
| ing-0016 | Tiêu đen xay | Gia vị | hạt tiêu đen xay |
| ing-0017 | Cải bẹ xanh | Rau củ | cải xanh, cải cay |
| ing-0018 | Thịt heo băm | Thịt | thịt lợn băm, thịt heo xay, thịt lợn xay |
| ing-0019 | Cơm trắng đã nấu | Ngũ cốc | cơm trắng chín |
| ing-0020 | Cà rốt | Rau củ | — |
| ing-0021 | Đậu Hà Lan | Rau củ | — |
| ing-0022 | Đậu hũ non | Đậu | đậu phụ non |
| ing-0023 | Nấm shimeji | Nấm | nấm hải sản shimeji |
| ing-0024 | Nước tương | Gia vị | xì dầu |
| ing-0025 | Bột bắp | Gia vị | bột ngô |
| ing-0026 | Bắp cải trắng | Rau củ | bắp cải xanh |
| ing-0027 | Muối ăn | Gia vị | muối |

## Gà chiên nước mắm

**ID preview và catalog** sample-ga-chien-nuoc-mam. **Khẩu phần gốc** 2 người. **Thời gian** 10 phút chuẩn bị, 18 phút nấu.

Cánh gà áp chảo giòn da, áo nước mắm tỏi ngọt mặn.

**Ảnh nguồn** [recipe_ga_chien.jpg](../../app/src/main/res/drawable-nodpi/recipe_ga_chien.jpg). **Dụng cụ** Chảo, Kẹp gắp.

### Nguyên liệu

- Cánh gà (ing-0006) · 450 g
- Dầu ăn (ing-0012) · 25 ml
- Tỏi (ing-0010) · 12 g
- Nước mắm (ing-0009) · 25 ml
- Đường trắng (ing-0011) · 16 g
- Nước (ing-0005) · 30 ml
- Hành lá (ing-0013) · 8 g

### Cách nấu

1. **Sơ chế và pha sốt.** Thấm khô cánh gà, chặt ở khớp. Băm tỏi, thái hành. Khuấy tan đường trong nước và nước mắm.
2. **Chiên cánh gà.** Đun dầu rồi áp chảo gà lửa vừa, trở để chín đều. Đo ở phần thịt dày nhất, để đầu nhiệt kế tránh chạm xương. Gắp gà ra khi phần thịt đạt 74°C, rồi chắt bớt dầu, để lại một lớp mỏng.
3. **Áo sốt.** Phi tỏi trong phần dầu còn lại, thêm sốt và đun sủi. Cho gà vào đảo đến khi sốt bám, tắt bếp và rắc hành.

**Mẹo** Cho sốt vào cuối để tránh cháy đường.

## Thịt kho trứng

**ID preview và catalog** preview-vn-thit-kho-trung. **Khẩu phần gốc** 2 người. **Thời gian** 15 phút chuẩn bị, 45 phút nấu.

Ba chỉ kho lửa nhỏ với trứng gà, nước kho mặn ngọt.

**Ảnh nguồn** [recipe_thit_kho_trung.jpg](../../app/src/main/res/drawable-nodpi/recipe_thit_kho_trung.jpg). **Dụng cụ** Nồi kho, Nồi luộc.

### Nguyên liệu

- Thịt ba chỉ heo (ing-0007) · 350 g
- Trứng gà (ing-0008) · 2 quả
- Tỏi (ing-0010) · 8 g
- Nước mắm (ing-0009) · 25 ml
- Đường trắng (ing-0011) · 18 g
- Nước (ing-0005) · 350 ml
- Dầu ăn (ing-0012) · 8 ml

### Cách nấu

1. **Chuẩn bị thịt và trứng.** Cắt thịt miếng khoảng 3 cm, trộn với tỏi băm và nước mắm. Luộc trứng ngập mặt bằng nước riêng. Khi nước sôi, bắt đầu hẹn giờ 9 phút và duy trì sôi nhẹ. Kiểm tra lòng trắng và lòng đỏ đã đông chắc trước khi dùng, rồi làm nguội và bóc vỏ. Giữ riêng phần nước đã định lượng trong danh sách nguyên liệu để kho thịt. Hẹn giờ 9 phút (540 giây).
2. **Thắng màu và kho.** Cho đường và một ít nước lấy từ phần nước kho vào nồi khi còn nguội. Đun lửa vừa đến màu hổ phách rồi nhấc nồi khỏi bếp. Đứng lệch khỏi miệng nồi, dùng dụng cụ cán dài và rót từ từ phần nước kho ấm vào thành nồi vì nước đường nóng có thể bắn. Đặt nồi lại lên bếp, thêm dầu và thịt đã ướp. Khi nước kho sôi nhẹ trở lại, bắt đầu hẹn giờ 30 phút và giữ lửa liu riu. Kiểm tra thịt đã chín và bắt đầu mềm trước khi cho trứng vào. Hẹn giờ 30 phút (1800 giây).
3. **Kho cùng trứng.** Cho trứng đã bóc vỏ vào nồi. Khi nước kho sôi nhẹ trở lại, bắt đầu hẹn giờ 10 phút. Trở trứng một lần trong lúc kho. Kiểm tra thịt đã mềm và chín kỹ, nếm nước kho rồi tắt bếp. Hẹn giờ 10 phút (600 giây).

**Mẹo** Canh màu đường sát vì đường chuyển từ hổ phách sang cháy rất nhanh.

## Canh cà chua trứng

**ID preview và catalog** preview-vn-canh-ca-chua-trung. **Khẩu phần gốc** 2 người. **Thời gian** 8 phút chuẩn bị, 12 phút nấu.

Canh cà chua chua nhẹ với vân trứng và hành lá.

**Ảnh nguồn** [recipe_canh_ca_chua_trung.jpg](../../app/src/main/res/drawable-nodpi/recipe_canh_ca_chua_trung.jpg). **Dụng cụ** Nồi, Đũa.

### Nguyên liệu

- Cà chua (ing-0002) · 2 quả
- Trứng gà (ing-0008) · 2 quả
- Nước (ing-0005) · 650 ml
- Dầu ăn (ing-0012) · 10 ml
- Nước mắm (ing-0009) · 10 ml
- Hành lá (ing-0013) · 10 g

### Cách nấu

1. **Sơ chế.** Bổ múi cà chua, cắt hành lá và đánh tan trứng trong bát.
2. **Nấu nước canh.** Xào cà chua trong dầu khoảng 3 phút. Thêm nước và nước mắm. Khi nước canh sôi, hạ lửa và bắt đầu hẹn giờ 5 phút. Kiểm tra cà chua đã mềm trước khi cho trứng. Hẹn giờ 5 phút (300 giây).
3. **Tạo vân trứng.** Đổ trứng thành dòng mảnh vào canh đang sôi nhẹ. Đợi trứng đông hoàn toàn, khuấy nhẹ một vòng rồi thêm hành.

**Mẹo** Rót trứng chậm và tránh khuấy mạnh để vân trứng rõ.

## Rau muống xào tỏi

**ID preview và catalog** preview-vn-rau-muong-xao-toi. **Khẩu phần gốc** 2 người. **Thời gian** 10 phút chuẩn bị, 7 phút nấu.

Rau muống xào nhanh với tỏi, giữ thân rau giòn.

**Ảnh nguồn** [recipe_rau_muong_xao_toi.jpg](../../app/src/main/res/drawable-nodpi/recipe_rau_muong_xao_toi.jpg). **Dụng cụ** Chảo rộng, Rổ.

### Nguyên liệu

- Rau muống (ing-0014) · 350 g
- Tỏi (ing-0010) · 15 g
- Dầu ăn (ing-0012) · 15 ml
- Muối ăn (ing-0027) · 2 g

### Cách nấu

1. **Nhặt rau.** Bỏ gốc già, cắt rau vừa ăn, rửa và để thật ráo. Băm tỏi.
2. **Xào lửa lớn.** Phi một nửa tỏi trong dầu. Thêm thân rau trước, tiếp đến lá và muối. Đảo nhanh đến khi rau vừa chín.
3. **Hoàn thiện.** Cho phần tỏi còn lại, đảo khoảng 30 giây cho dậy mùi rồi trút rau ra đĩa.

**Mẹo** Nếu chảo nhỏ, xào từng mẻ để rau không bị om nước.

## Cá kho tộ

**ID preview và catalog** preview-vn-ca-kho-to. **Khẩu phần gốc** 2 người. **Thời gian** 12 phút chuẩn bị, 25 phút nấu.

Cá basa cắt khoanh kho nước mắm, tỏi và tiêu đen.

**Ảnh nguồn** [recipe_ca_kho_to.jpg](../../app/src/main/res/drawable-nodpi/recipe_ca_kho_to.jpg). **Dụng cụ** Nồi đáy dày, Kẹp gắp.

### Nguyên liệu

- Cá basa (ing-0015) · 360 g
- Tỏi (ing-0010) · 10 g
- Nước mắm (ing-0009) · 24 ml
- Đường trắng (ing-0011) · 14 g
- Dầu ăn (ing-0012) · 10 ml
- Nước (ing-0005) · 150 ml
- Tiêu đen xay (ing-0016) · 1 g
- Hành lá (ing-0013) · 8 g

### Cách nấu

1. **Ướp cá.** Thấm khô cá, ướp với tỏi băm, nước mắm, tiêu và nửa đường trong lúc chuẩn bị nồi.
2. **Kho cá.** Cho phần đường còn lại và một ít nước lấy từ phần nước kho vào nồi khi còn nguội. Đun lửa vừa đến màu hổ phách rồi nhấc nồi khỏi bếp. Đứng lệch khỏi miệng nồi và rót từ từ phần nước kho ấm vào thành nồi bằng dụng cụ cán dài vì nước đường nóng có thể bắn. Đặt nồi lại lên bếp, thêm dầu, cá và nước ướp. Khi nước kho sôi nhẹ trở lại, bắt đầu hẹn giờ 18 phút và kho liu riu. Kiểm tra phần thịt dày của cá đã đạt 63°C trước khi cô nước kho. Hẹn giờ 18 phút (1080 giây).
3. **Cô nước kho.** Vén nắp, rưới nước kho lên mặt cá đến khi nước sệt và cá chín, phần dày đạt 63°C. Rắc hành lá.

**Mẹo** Dùng thìa rưới nước kho thay cho lật nhiều lần để cá ít vỡ.

## Canh cải nấu thịt bằm

**ID preview và catalog** preview-vn-canh-cai-nau-thit-bam. **Khẩu phần gốc** 2 người. **Thời gian** 10 phút chuẩn bị, 12 phút nấu.

Canh cải bẹ xanh với thịt heo băm, nước thanh và hơi cay nhẹ tự nhiên.

**Ảnh nguồn** [recipe_canh_cai_nau_thit_bam.jpg](../../app/src/main/res/drawable-nodpi/recipe_canh_cai_nau_thit_bam.jpg). **Dụng cụ** Nồi, Vá.

### Nguyên liệu

- Cải bẹ xanh (ing-0017) · 230 g
- Thịt heo băm (ing-0018) · 120 g
- Nước (ing-0005) · 650 ml
- Tỏi (ing-0010) · 6 g
- Dầu ăn (ing-0012) · 10 ml
- Nước mắm (ing-0009) · 12 ml

### Cách nấu

1. **Chuẩn bị.** Rửa cải, cắt khúc và để riêng phần cuống. Băm tỏi, trộn thịt với nửa nước mắm.
2. **Nấu nước thịt.** Phi tỏi với dầu, xào thịt tơi. Thêm nước và phần nước mắm còn lại. Đun sôi, hớt bọt và nấu đến khi thịt heo băm đạt 71°C.
3. **Cho cải vào.** Cho cuống trước, rồi thêm lá; nấu khoảng 2 phút đến khi cải vừa mềm.

**Mẹo** Bát canh sẽ trong hơn nếu hớt bọt trước khi cho cải.

## Cơm chiên trứng

**ID preview và catalog** preview-vn-com-chien-trung. **Khẩu phần gốc** 2 người. **Thời gian** 10 phút chuẩn bị, 10 phút nấu.

Cơm rang tơi hạt với trứng, cà rốt, đậu Hà Lan và hành lá.

**Ảnh nguồn** [recipe_com_chien_trung.jpg](../../app/src/main/res/drawable-nodpi/recipe_com_chien_trung.jpg). **Dụng cụ** Chảo rộng, Xẻng đảo.

### Nguyên liệu

- Cơm trắng đã nấu (ing-0019) · 400 g
- Trứng gà (ing-0008) · 2 quả
- Cà rốt (ing-0020) · 60 g
- Đậu Hà Lan (ing-0021) · 45 g
- Hành lá (ing-0013) · 12 g
- Nước tương (ing-0024) · 15 ml
- Dầu ăn (ing-0012) · 20 ml

### Cách nấu

1. **Chuẩn bị.** Tách hạt cơm đã làm nguội an toàn, thái hạt lựu cà rốt, thái hành và đánh tan trứng.
2. **Xào rau và trứng.** Dùng một nửa dầu xào cà rốt và đậu Hà Lan đến mềm vừa. Gạt sang bên, cho trứng vào đảo tới khi đông và tơi.
3. **Chiên cơm.** Thêm dầu còn lại và cơm, đảo trên lửa vừa lớn. Nêm nước tương và đảo đều cho trứng chín hẳn. Nếu dùng cơm đã bảo quản lạnh, hâm tới 74°C ở nhiều vị trí trước khi rắc hành và dùng ngay.

**Mẹo** Nếu nấu cơm trước, chia vào hộp nông sạch để làm nguội nhanh, lý tưởng trong 1 giờ, rồi đậy kín và cất tủ lạnh. Dùng trong 24 giờ và chỉ hâm lại một lần.

## Đậu hũ non sốt nấm

**ID preview và catalog** preview-vn-dau-hu-non-sot-nam. **Khẩu phần gốc** 2 người. **Thời gian** 10 phút chuẩn bị, 12 phút nấu.

Đậu hũ non mềm ăn cùng nấm shimeji và sốt nước tương.

**Ảnh nguồn** [recipe_dau_hu_non_sot_nam.jpg](../../app/src/main/res/drawable-nodpi/recipe_dau_hu_non_sot_nam.jpg). **Dụng cụ** Chảo, Phới nhỏ.

### Nguyên liệu

- Đậu hũ non (ing-0022) · 300 g
- Nấm shimeji (ing-0023) · 150 g
- Tỏi (ing-0010) · 8 g
- Dầu ăn (ing-0012) · 12 ml
- Nước tương (ing-0024) · 25 ml
- Nước (ing-0005) · 130 ml
- Bột bắp (ing-0025) · 6 g
- Hành lá (ing-0013) · 8 g

### Cách nấu

1. **Sơ chế.** Cắt đậu miếng dày, bỏ gốc nấm và tách cụm. Băm tỏi, thái hành, hòa bột bắp với một phần nước lạnh.
2. **Nấu sốt nấm.** Phi tỏi trong dầu rồi xào nấm. Thêm nước tương và phần nước chưa dùng để hòa bột. Khi sốt bắt đầu sôi nhẹ, bắt đầu hẹn giờ 3 phút. Kiểm tra nấm đã mềm và chín đều trước khi cho đậu. Hẹn giờ 3 phút (180 giây).
3. **Làm nóng đậu.** Trượt đậu vào chảo, rưới sốt và nấu nhẹ vài phút cho đậu nóng. Khuấy lại nước bột, rót vào phần sốt, đun sôi nhẹ đến sánh rồi thêm hành.

**Mẹo** Lắc nhẹ chảo thay vì đảo mạnh để giữ miếng đậu.

## Bắp cải xào trứng

**ID preview và catalog** preview-vn-bap-cai-xao-trung. **Khẩu phần gốc** 2 người. **Thời gian** 8 phút chuẩn bị, 8 phút nấu.

Bắp cải thái sợi xào trứng tơi, nêm nước mắm và tiêu nhẹ.

**Ảnh nguồn** [recipe_bap_cai_xao_trung.jpg](../../app/src/main/res/drawable-nodpi/recipe_bap_cai_xao_trung.jpg). **Dụng cụ** Chảo, Đũa.

### Nguyên liệu

- Bắp cải trắng (ing-0026) · 300 g
- Trứng gà (ing-0008) · 2 quả
- Tỏi (ing-0010) · 8 g
- Dầu ăn (ing-0012) · 15 ml
- Nước mắm (ing-0009) · 10 ml
- Tiêu đen xay (ing-0016) · 0.5 g

### Cách nấu

1. **Sơ chế.** Bỏ lõi cứng, thái sợi bắp cải rồi rửa và để ráo. Băm tỏi, đánh trứng với tiêu.
2. **Xào bắp cải.** Phi tỏi với dầu rồi cho bắp cải vào đảo lửa vừa lớn. Nêm nước mắm khi rau bắt đầu mềm.
3. **Thêm trứng.** Gạt rau sang một bên, đổ trứng vào phần chảo trống. Khi trứng vừa đông, đảo tơi với rau và nấu tới khi trứng chín hoàn toàn.

**Mẹo** Để rau ráo trước khi xào giúp món không bị loãng vị.

## Bảo toàn danh mục Khám phá

- `cat-vietnamese-soup` (`Món canh`) bổ sung cho Canh cà chua trứng và Canh cải nấu thịt bằm. Cả hai món giữ `Canh & súp` và `Món Việt`.
- `cat-vegetable-dishes` (`Món rau`) bổ sung cho Rau muống xào tỏi, Bắp cải xào trứng và Đậu hũ non sốt nấm. Giữ các danh mục hiện có của từng món và giữ nguyên nhãn chế độ ăn.
- `CatalogCandidateTest` kiểm tra năm món trong hai danh mục, mỗi tên khớp một thẻ và thẻ mở được chi tiết đầy đủ với định lượng catalog.

## Kiểm thử candidate trên emulator

Sau khi build và cài hai APK, dùng `adb push firebase/catalog/catalog-revision-2-candidate.json /data/local/tmp/n2-catalog-candidate.json` từ thư mục gốc repo. Chạy `CatalogCandidateTest` bằng `OfflineTestRunner` với `-e catalogCandidate true`. Lượt instrumentation mặc định không bật cờ này.

## Sau khi nhóm duyệt

1. GET live và lưu bản sao node /catalog. Nếu live đã đổi so với revision 1 đã đối chiếu, hợp nhất dữ liệu đang công bố, giữ tombstone và tăng revision từ bản live mới nhất.
2. Điền publishedAtMillis và updatedAtMillis thực tế cho chín món mới, chỉ chuyển nội dung đã duyệt sang catalog-approved.json. Sau đó chạy validation, build và full instrumentation theo checkpoint phát hành.
3. Deploy Hosting trước, GET tất cả đường dẫn cover-v1.jpg mới để kiểm tra HTTP 200 và nội dung ảnh. Chỉ sau đó dùng Firebase CLI ghi toàn bộ snapshot đã duyệt vào đúng node /catalog theo firebase/README.md. Không deploy Rules trong đợt này.
4. GET lại catalog và kiểm tra ứng dụng nhận revision mới, mở hai món liên tiếp và dùng snapshot cùng ảnh đã lưu khi offline. Nếu cần hoàn tác, công bố snapshot đã duyệt với revision cao hơn và giữ tombstone cho món đã công bố nay bị gỡ.
