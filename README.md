# StudyKita (Java Swing/AWT)

Student / Teacher study app based on the StudyKita Figma screens.

## Run
    javac -d out app/*.java model/*.java data/*.java ai/*.java practice/*.java ui/*.java components/*.java music/*.java
    java -cp out app.Main
(or open the folder in NetBeans / IntelliJ / VS Code and run `app.Main`). On the first run demo data is created.

Demo accounts (password for all: `Study123!`):
- Students: `aisyah`, `hana`, `hakim`, `meilin`, `arjun`
- Teachers: `syahmi` (Mathematics), `kavita` (Chemistry), `fahmi` (Physics)

Or press Register: username 2-15 chars; password at least 4 chars with 1 number, 1 letter and 1 special character.
If you ran an older version, delete its old .txt files first (formats changed).

## Screens
- Logged out: "Please Log In / Sign Up to Continue", Log In and Register dialogs.
- Student: Dashboard (study rhythm, streak, friends leaderboard, tasks completed, teacher homework with Import proof / Send),
  My subjects, Study tasks (Today / Upcoming / Completed / Past Due), Teachers, Friends (+Add Friend), Group messages (+Create Group),
  chats with saved messages. Marketplace is a placeholder (no design provided).
- Teacher registration asks for a Field of Study. My Classes > Add / Edit Class sets which students can access the class (students only see classes they are in). Slides are imported per chapter: My Classes > Total Chapters > View All > Add chapter > Import PDF. The AI then summarises the slides; students click the chapter (on My subjects) to read the summary in the main frame, and teachers can Replace slides or Regenerate summary.
- Teacher: Dashboard (students' submissions, Give homework), My Classes (Add / Edit class, View All students / homework / chapters), Students chat.
- Register: students choose their level of study (Form 1-5) from a dropdown; teachers give their field of study. The class Form is also a dropdown, and only students of that form can be added to the class.
- Practice (students): every chapter on My subjects has a Practice button (also on the chapter page). Choose a timed multiple-choice test (1-20 questions, Easy/Medium/Hard, up to 1 h 15 min) or flashcards. The AI writes the questions / cards only from the slides the teacher imported. After submitting you get the percentage, the Malaysian SPM grade (A+ to G), and a review of every question with the AI's explanation. Each new test avoids questions the student already had.
- AI study buddy panel on every screen (needs an API key; otherwise a fallback message appears and the app keeps working).

## AI setup (for evaluator)
1. Copy `config.txt.example` to `config.txt`.
2. Put the real key after `API_KEY=` (optionally `API_URL`, `MODEL` for an OpenAI-compatible endpoint).
3. Replies are appended to `ai_log.txt`. `config.txt` is git-ignored.

## File formats ('|' separated)
- users.txt        id|username|passwordHash(SHA-256)|fullName|role|fieldOfStudy|formLevel  (field: teachers, form: students Form 1-5; '-' otherwise)
- courses.txt      code|title|form|teacherId|targetHours
- enrollments.txt  courseCode|studentId   (which students can access a class)
- chapters.txt     courseCode|number|title|slidesFile|aiSummary  (slide PDFs are copied into the slides/ folder; new lines saved as &#10;)
- homework.txt     id|courseCode|title|resource|dueDate
- submissions.txt  homeworkId|studentId|proof|submitted|date
- study_items.txt  type|id|ownerId|courseCode|topic|note|minutes|completed|extra|dueDate|completedDate
- friends.txt      userA|userB
- groups.txt       id|name|memberId,memberId,...
- messages.txt     chatKey|senderId|time|text   (dm:smallerId-largerId or g:groupId)
- study_report.txt generated report, ai_log.txt AI replies
- practice_log.txt every submitted practice test: student, chapter, settings, score, SPM grade, each question with the student's answer, the correct answer and the AI explanation

## Project layout (packages)
- `app`        Main
- `model`      User, Course, Chapter, Homework, Submission, Enrollment, Friendship, ChatGroup, ChatMessage, StudyItem (abstract), ReadingTask, PracticeTask
- `data`       StudyManager, FileManager, PdfText (library-free PDF text reader)
- `ai`         AIHelper, AIServiceException
- `practice`   PracticeView, PracticeHelper, PracticeLog, QuizQuestion, Flashcard
- `ui`         AppFrame (incl. sidebar, top bar, pages, AI panel), AuthDialog, Popup (styled pop-ups)
- `components` Theme, RoundPanel, RoundButton, BarChart
- `music`      SpotifyPlayer
All objects live in plain arrays with counters in StudyManager (no ArrayList/HashMap).

## Demo data
The zip includes slides/MATH_ch2_number_bases.pdf (sample lecture slides). Keep the slides/ folder next to the program (the folder you run it from) so Mathematics chapter 2 can be practised straight away once an API key is set. Danial is a Form 5 student, so he cannot be added to the Form 4 classes.
