import { BrowserRouter as Router, Routes, Route } from 'react-router-dom';
import Dashboard from './Dashboard';
import RegisterForm from './RegisterForm';
import LoginForm from './LoginForm';
import CreateGroupForm from './CreateGroupForm';
import GroupDetail from './GroupDetail';
import GroupEdit from './GroupEdit';

function App() {
  return (
    <Router>
      <div className="App">
        <Routes>
          {/* Hlavní stránka s dlaždicemi (rozcestník) */}
          <Route path="/" element={<Dashboard />} />
          
          {/* Stránka s vaším registračním formulářem */}
          <Route path="/register" element={<RegisterForm />} />
          
          {/* Případně sem můžete v budoucnu přidat přihlášení: */}
          <Route path="/login" element={<LoginForm />} />

          {/* Založení sportovní skupiny */}
          <Route path="/groups/create" element={<CreateGroupForm />} />

          {/* Detail sportovní skupiny (z menu i přímý odkaz podle ID) */}
          <Route path="/groups/detail" element={<GroupDetail />} />
          <Route path="/groups/:groupId" element={<GroupDetail />} />

          {/* Editace sportovní skupiny (z menu i přímý odkaz podle ID) */}
          <Route path="/groups/edit" element={<GroupEdit />} />
          <Route path="/groups/:groupId/edit" element={<GroupEdit />} />
        </Routes>
      </div>
    </Router>
  );
}

export default App;