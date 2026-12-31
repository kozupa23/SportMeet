import { BrowserRouter as Router, Routes, Route } from 'react-router-dom';
import Dashboard from './Dashboard';
import RegisterForm from './RegisterForm';
import LoginForm from './LoginForm';
import CreateGroupForm from './CreateGroupForm';
import GroupDetail from './GroupDetail';
import GroupEdit from './GroupEdit';
import CreateEventForm from './CreateEventForm';
import EventDetail from './EventDetail';

function App() {
  return (
    // Zapíná směrování na straně klienta (přepínání pohledů bez obnovení stránky)
    <Router>
      <div className="App">
        <Routes>
          <Route path="/" element={<Dashboard />} />
          <Route path="/register" element={<RegisterForm />} />
          <Route path="/login" element={<LoginForm />} />
          <Route path="/groups/create" element={<CreateGroupForm />} />
          <Route path="/groups/detail" element={<GroupDetail />} />
          <Route path="/groups/:groupId" element={<GroupDetail />} />
          <Route path="/groups/edit" element={<GroupEdit />} />
          <Route path="/groups/:groupId/edit" element={<GroupEdit />} />
          <Route path="/events/create" element={<CreateEventForm />} />
          <Route path="/groups/:groupId/events/create" element={<CreateEventForm />} />
          <Route path="/events/detail" element={<EventDetail openPickerOnStart />} />
          <Route path="/events/:eventId" element={<EventDetail />} />
          <Route path="/groups/:groupId/events/:eventId" element={<EventDetail />} />
        </Routes>
      </div>
    </Router>
  );
}

export default App;